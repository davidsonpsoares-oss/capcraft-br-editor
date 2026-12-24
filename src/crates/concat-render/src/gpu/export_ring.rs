//! Ordered readbacks for SDR export. A slot is returned only after unmapping.
use super::*;
use std::sync::mpsc::{Receiver, channel};

#[derive(Default)]
pub struct Ring {
    slots: Vec<wgpu::Buffer>,
    pub nv12: bool,
    pub conversion: Option<(wgpu::ComputePipeline, wgpu::Buffer)>,
}

pub enum Picture {
    Rgba(Frame),
    Nv12(Vec<u8>, usize),
}

pub enum Pending {
    Ready(Frame),
    Mapped {
        buffer: wgpu::Buffer,
        submission: wgpu::SubmissionIndex,
        rx: Receiver<Result<(), wgpu::BufferAsyncError>>,
        width: u32,
        height: u32,
        stride: usize,
    },
}

impl Ring {
    pub fn submit(&mut self, gpu: &mut WgpuCompositor, plan: &FramePlan) -> Result<Pending, String> {
        let (width, height) = (plan.width, plan.height);
        let oom = gpu.device.push_error_scope(wgpu::ErrorFilter::OutOfMemory);
        let validation = gpu.device.push_error_scope(wgpu::ErrorFilter::Validation);
        let (draws, vertices) = gpu.prepare(plan);
        gpu.write_vertices(&vertices);
        let (canvas, texture, view) = gpu.canvas(width, height);
        gpu.target(width, height);
        let target = gpu.current_target();
        let output = target.texture.create_view(&Default::default());
        let mut cmd = gpu.encode(&view, &texture, &draws, clear_of(plan.canvas));
        gpu.resolve(&mut cmd, (width, height), canvas, &output);
        let stride = if self.nv12 { (width as usize).div_ceil(256) * 256 } else { target.padded_row };
        let size = (stride * (height as usize + if self.nv12 { height as usize / 2 } else { 0 })) as u64;
        let buffer = self.slots.pop().unwrap_or_else(|| gpu.device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("export readback"),
            size,
            usage: wgpu::BufferUsages::COPY_DST | wgpu::BufferUsages::MAP_READ,
            mapped_at_creation: false,
        }));
        if self.nv12 {
            let (pipeline, planes) = self.conversion.get_or_insert_with(|| {
                let module = gpu.device.create_shader_module(wgpu::ShaderModuleDescriptor {
                    label: Some("BT.709 limited"), source: wgpu::ShaderSource::Wgsl(include_str!("export_nv12.wgsl").into()),
                });
                let pipeline = gpu.device.create_compute_pipeline(&wgpu::ComputePipelineDescriptor {
                    label: Some("NV12"), layout: None, module: &module,
                    entry_point: Some("convert"), compilation_options: Default::default(), cache: None,
                });
                let planes = gpu.device.create_buffer(&wgpu::BufferDescriptor {
                    label: Some("NV12 planes"), size,
                    usage: wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_SRC,
                    mapped_at_creation: false,
                });
                (pipeline, planes)
            });
            let group = gpu.device.create_bind_group(&wgpu::BindGroupDescriptor {
                label: None, layout: &pipeline.get_bind_group_layout(0),
                entries: &[
                    wgpu::BindGroupEntry { binding: 0, resource: wgpu::BindingResource::TextureView(&output) },
                    wgpu::BindGroupEntry { binding: 1, resource: planes.as_entire_binding() },
                ],
            });
            {
                let mut pass = cmd.begin_compute_pass(&wgpu::ComputePassDescriptor { label: None, timestamp_writes: None });
                pass.set_pipeline(pipeline);
                pass.set_bind_group(0, &group, &[]);
                pass.dispatch_workgroups(width.div_ceil(32), height.div_ceil(16), 1);
            }
            cmd.copy_buffer_to_buffer(planes, 0, &buffer, 0, size);
        } else {
        cmd.copy_texture_to_buffer(
            target.texture.as_image_copy(),
            wgpu::TexelCopyBufferInfo {
                buffer: &buffer,
                layout: wgpu::TexelCopyBufferLayout {
                    offset: 0, bytes_per_row: Some(stride as u32), rows_per_image: Some(height),
                },
            },
            wgpu::Extent3d { width, height, depth_or_array_layers: 1 },
        );
        }
        let submission = gpu.queue.submit([cmd.finish()]);
        gpu.retire();
        let (tx, rx) = channel();
        buffer.slice(..).map_async(wgpu::MapMode::Read, move |v| { let _ = tx.send(v); });
        let refused = pollster::block_on(validation.pop());
        let memory = pollster::block_on(oom.pop());
        if let Some(error) = refused.or(memory) {
            return Err(format!("GPU: {error}"));
        }
        Ok(Pending::Mapped { buffer, submission, rx, width, height, stride })
    }

    pub fn collect(&mut self, gpu: &mut WgpuCompositor, item: Pending) -> Result<Picture, String> {
        let (buffer, submission, rx, width, height, stride) = match item {
            Pending::Ready(frame) => return Ok(Picture::Rgba(frame)),
            Pending::Mapped { buffer, submission, rx, width, height, stride } =>
                (buffer, submission, rx, width, height, stride),
        };
        let start = std::time::Instant::now();
        gpu.device.poll(wgpu::PollType::Wait {
            submission_index: Some(submission), timeout: Some(DEVICE_WAIT),
        }).map_err(|e| format!("GPU poll: {e}"))?;
        rx.recv_timeout(DEVICE_WAIT).map_err(|e| e.to_string())?.map_err(|e| e.to_string())?;
        gpu.read_back_wait += start.elapsed();
        if self.nv12 {
            let bytes = buffer.slice(..).get_mapped_range().map_err(|e| e.to_string())?.to_vec();
            buffer.unmap();
            self.slots.push(buffer);
            return Ok(Picture::Nv12(bytes, stride));
        }
        let mut frame = Frame::transparent(width, height);
        {
            let data = buffer.slice(..).get_mapped_range().map_err(|e| e.to_string())?;
            let row = width as usize * 4;
            for (from, to) in data.chunks_exact(stride).zip(frame.pixels_mut().chunks_exact_mut(row)) {
                to.copy_from_slice(&from[..row]);
                for pixel in to.chunks_exact_mut(4) { pixel[3] = 255; }
            }
        }
        buffer.unmap();
        self.slots.push(buffer);
        Ok(Picture::Rgba(frame))
    }
}
