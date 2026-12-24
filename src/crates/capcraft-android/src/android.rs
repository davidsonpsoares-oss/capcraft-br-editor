// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 Jareer and Concat contributors
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! The Java VM and the app's context, for the parts of the engine that
//! reach Android's own services through them: the sound device (cpal opens
//! it through `ndk-context`).
//!
//! The Kotlin bindings load this library through JNA, which never calls
//! `JNI_OnLoad`; so the app also loads it once with `System.loadLibrary`
//! (which does) and then hands its context over through
//! `NativeContext.init`. The only unsafe code in the crate is here: two
//! pointers kept for the life of the process.
#![allow(unsafe_code)]

use std::ffi::c_void;
use std::sync::atomic::{AtomicPtr, Ordering};

use jni_sys::{JNI_VERSION_1_6, JNIEnv, JavaVM, jclass, jint, jobject};

static VM: AtomicPtr<JavaVM> = AtomicPtr::new(std::ptr::null_mut());

/// Called by the system when `System.loadLibrary` loads this library: the
/// Java VM, kept for [`Java_io_github_artcraftandroid_capcraft_NativeContext_init`].
///
/// # Safety
///
/// The system passes a valid JavaVM pointer that lives as long as the
/// process.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn JNI_OnLoad(vm: *mut JavaVM, _reserved: *mut c_void) -> jint {
    VM.store(vm, Ordering::Release);
    #[cfg(target_os = "android")]
    if !vm.is_null() {
        // SAFETY: `vm` is the process-lifetime JavaVM pointer provided by ART;
        // libavcodec's MediaCodec wrappers need it before any decoder opens.
        unsafe { concat_media::set_android_java_vm(vm.cast()) };
    }
    JNI_VERSION_1_6
}

/// `NativeContext.init(context)`: keeps a global reference to the app's
/// context and gives it, with the VM, to `ndk-context`. Later calls do
/// nothing.
///
/// # Safety
///
/// Called by the Java VM with a valid environment and a live context object.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_io_github_artcraftandroid_capcraft_NativeContext_init(
    env: *mut JNIEnv,
    _class: jclass,
    context: jobject,
) {
    static DONE: std::sync::Once = std::sync::Once::new();
    let vm = VM.load(Ordering::Acquire);
    if vm.is_null() || env.is_null() || context.is_null() {
        log::warn!("android: no Java VM or context to hand to the engine");
        return;
    }
    DONE.call_once(|| {
        // SAFETY: `env` is the calling thread's environment, valid for this
        // call; the function table it points to is the VM's.
        let global = unsafe {
            match (**env).NewGlobalRef {
                Some(new_global_ref) => new_global_ref(env, context),
                None => std::ptr::null_mut(),
            }
        };
        if global.is_null() {
            log::warn!("android: could not keep the app's context");
            return;
        }
        // SAFETY: both pointers stay valid for the life of the process: the
        // VM is the process's, and the global reference is never deleted.
        unsafe { ndk_context::initialize_android_context(vm.cast(), global.cast()) };
        #[cfg(target_os = "android")]
        // SAFETY: as above; the VM outlives the process, and MediaCodec's
        // wrappers need it even when this call is the first they learn of it.
        unsafe {
            concat_media::set_android_java_vm(vm.cast());
        }
        log::info!("android: context handed to the engine");
    });
}

/// Holds the calling thread attached to the Java VM until dropped.
///
/// Work that both decodes through MediaCodec and reports to Kotlin needs it:
/// libavcodec attaches the thread and keeps the environment it was given,
/// while JNA, which carries the reports, detaches the threads it finds
/// attached by no Java code. The next frame would then be asked for through
/// an environment that is gone. A thread attached before either of them
/// looks is left alone by both.
pub(crate) struct Attached(bool, std::marker::PhantomData<*const ()>);

impl Attached {
    pub(crate) fn new() -> Self {
        let vm = VM.load(Ordering::Acquire);
        if vm.is_null() {
            return Self(false, std::marker::PhantomData);
        }
        let mut env: *mut c_void = std::ptr::null_mut();
        // SAFETY: `vm` is the process-lifetime JavaVM pointer; both calls
        // only write the environment pointer given to them.
        let attached = unsafe {
            let known = (**vm)
                .GetEnv
                .is_some_and(|get| get(vm, &mut env, JNI_VERSION_1_6) == jni_sys::JNI_OK);
            !known
                && (**vm).AttachCurrentThread.is_some_and(|attach| {
                    attach(vm, &mut env, std::ptr::null_mut()) == jni_sys::JNI_OK
                })
        };
        Self(attached, std::marker::PhantomData)
    }
}

impl Drop for Attached {
    fn drop(&mut self) {
        if self.0 {
            let vm = VM.load(Ordering::Acquire);
            // SAFETY: this thread was attached by `new`, and the value does
            // not leave it; no Java frame is below a thread of the engine's.
            unsafe {
                if let Some(detach) = (**vm).DetachCurrentThread {
                    detach(vm);
                }
            }
        }
    }
}
