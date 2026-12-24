// SPDX-License-Identifier: AGPL-3.0-or-later
// SPDX-FileCopyrightText: 2026 CapCraft contributors

//! Words behind the person: the main track's pictures under some titles are
//! laid again right over them, for only as long as the titles show, with
//! their background taken off by the segmentation model - so the person
//! covers the words and the scene does not. The timeline keeps which copies
//! were made for which titles (`capcraftBehind`), so it comes off again, each
//! way in one undo step. Only the stretch the titles cover is analysed.

use std::sync::Arc;

use concat_project::Command;
use concat_project::commands::TrimEdge;
use concat_project::model::{ClipKind, Cutout, CutoutMode, Subject, Timeline};
use serde_json::{Value, json};

use crate::MobileError;
use crate::lanes;
use crate::session::{MobileSession, State, copy_look};
use crate::speech::SpeechListener;

/// Where the timeline keeps the titles that are behind the person: a list of
/// `{"texts": [...], "copies": [...]}`.
pub const BEHIND: &str = "capcraftBehind";

/// Titles closer than this, in seconds, share a copy: a caption every second
/// would otherwise cut the person into as many clips.
const JOIN: f64 = 1.0;

/// The shortest stretch worth a copy, in seconds.
const SHORTEST: f64 = 0.05;

fn ids(value: &Value, key: &str) -> Vec<String> {
    value
        .get(key)
        .and_then(Value::as_array)
        .into_iter()
        .flatten()
        .filter_map(Value::as_str)
        .map(str::to_owned)
        .collect()
}

fn groups(timeline: &Timeline) -> Vec<Value> {
    match timeline.extra.get(BEHIND) {
        Some(Value::Array(list)) => list.clone(),
        _ => Vec::new(),
    }
}

/// `spans` in order, the ones closer than [`JOIN`] made one.
fn joined(mut spans: Vec<(f64, f64)>) -> Vec<(f64, f64)> {
    spans.sort_by(|a, b| a.0.total_cmp(&b.0));
    let mut out: Vec<(f64, f64)> = Vec::new();
    for (from, to) in spans {
        match out.last_mut() {
            Some(last) if from - last.1 < JOIN => last.1 = last.1.max(to),
            _ => out.push((from, to)),
        }
    }
    out
}

/// The copies of the person with nothing left to do after clips were removed:
/// no words under them any more, or not the picture they were cut from. Left
/// there they were decoded and cut out for nothing - or stood over another
/// scene.
pub(crate) fn orphans(timeline: &Timeline) -> Vec<String> {
    let copies: Vec<String> = groups(timeline).iter().flat_map(|group| ids(group, "copies")).collect();
    if copies.is_empty() {
        return copies;
    }
    timeline
        .clips
        .iter()
        .filter(|copy| copies.contains(&copy.id))
        .filter(|copy| {
            let under = |kinds: &dyn Fn(&concat_project::model::Clip) -> bool| {
                timeline.clips.iter().any(|clip| {
                    clip.start < copy.start + copy.duration - SHORTEST
                        && copy.start < clip.start + clip.duration - SHORTEST
                        && kinds(clip)
                })
            };
            !under(&|clip| matches!(clip.kind, ClipKind::Text | ClipKind::Shape))
                || !under(&|clip| clip.media_id == copy.media_id && lanes::on_main(timeline, &clip.id))
        })
        .map(|copy| copy.id.clone())
        .collect()
}

#[uniffi::export]
impl MobileSession {
    /// Whether title `clip_id` is behind the person.
    pub fn is_behind(&self, clip_id: String) -> bool {
        let timeline = self.timeline();
        groups(&timeline).iter().any(|group| {
            ids(group, "texts").contains(&clip_id)
                && ids(group, "copies")
                    .iter()
                    .any(|copy| timeline.clips.iter().any(|clip| clip.id == *copy))
        })
    }

    /// Puts the titles `clip_ids` behind the person in the main track (`on`),
    /// or back in front of everything. The person's masks are then found on a
    /// thread of its own, reported through `listener`.
    pub fn text_behind(
        self: Arc<Self>,
        clip_ids: Vec<String>,
        on: bool,
        listener: Arc<dyn SpeechListener>,
    ) -> Result<(), MobileError> {
        let media = {
            let mut state = self.lock();
            let gesture = self.gesture();
            let made = Self::behind_commands(&mut state, &clip_ids, on, &gesture);
            state.session.end_gesture();
            // drawn at once without the masks; again when they are in
            let view = Self::changed(&mut state, None);
            let media = made?;
            if media.is_empty() {
                drop(state);
                listener.on_done(Some(view));
                return Ok(());
            }
            media
        };
        self.find_masks_of(media, listener)
    }
}

impl MobileSession {
    /// The edits for [`MobileSession::text_behind`] under one gesture. The
    /// bin items whose masks the copies need.
    fn behind_commands(
        state: &mut State,
        clip_ids: &[String],
        on: bool,
        gesture: &str,
    ) -> Result<Vec<String>, MobileError> {
        let timeline = state.session.project().active().clone();
        // whatever put any of these behind comes off first
        let (old, mut kept): (Vec<Value>, Vec<Value>) = groups(&timeline)
            .into_iter()
            .partition(|group| ids(group, "texts").iter().any(|id| clip_ids.contains(id)));
        let gone: Vec<String> = old
            .iter()
            .flat_map(|group| ids(group, "copies"))
            .filter(|copy| timeline.clips.iter().any(|clip| clip.id == *copy))
            .collect();
        if !gone.is_empty() {
            Self::apply_all(
                state,
                vec![Command::RemoveClips {
                    clip_ids: gone,
                    ripple: false,
                }],
                Some(gesture),
            )?;
        }
        let mut media: Vec<String> = Vec::new();
        if on {
            let (copies, wanted) = Self::lay_person(state, clip_ids, gesture)?;
            media = wanted;
            kept.push(json!({"texts": clip_ids, "copies": copies}));
        }
        Self::apply_all(
            state,
            vec![Command::SetTimelineExtra {
                key: BEHIND.to_owned(),
                value: (!kept.is_empty()).then_some(Value::Array(kept)),
            }],
            Some(gesture),
        )?;
        Ok(media)
    }

    /// Lays the person over the titles; the copies made and the bin items
    /// they show.
    fn lay_person(
        state: &mut State,
        clip_ids: &[String],
        gesture: &str,
    ) -> Result<(Vec<String>, Vec<String>), MobileError> {
        let timeline = state.session.project().active().clone();
        let titles: Vec<_> = timeline
            .clips
            .iter()
            .filter(|clip| clip_ids.contains(&clip.id))
            .collect();
        // over the highest of the titles' lanes, on a lane of its own
        let top = timeline
            .tracks
            .iter()
            .rposition(|track| titles.iter().any(|clip| clip.track_id == track.id))
            .ok_or_else(|| MobileError::Failed("That clip is gone.".to_owned()))?;
        let spans = joined(
            titles
                .iter()
                .map(|clip| (clip.start, clip.start + clip.duration))
                .collect(),
        );
        let mut parts = Vec::new();
        for clip in timeline.clips.iter().filter(|clip| {
            matches!(clip.kind, ClipKind::Video | ClipKind::Image)
                && lanes::on_main(&timeline, &clip.id)
        }) {
            for (from, to) in &spans {
                let (from, to) = (from.max(clip.start), to.min(clip.start + clip.duration));
                if to - from >= SHORTEST {
                    parts.push((clip, from, to));
                }
            }
        }
        if parts.is_empty() {
            return Err(MobileError::Failed("Add a video first.".to_owned()));
        }
        parts.sort_by(|a, b| a.1.total_cmp(&b.1));
        let lane = Self::apply_all(
            state,
            vec![Command::InsertTrack { index: top + 1 }],
            Some(gesture),
        )?
        .ok_or_else(|| MobileError::Failed("The new lane has no id.".to_owned()))?;
        let (mut copies, mut media) = (Vec::new(), Vec::new());
        for (clip, from, to) in parts {
            let copy = Self::apply_all(
                state,
                vec![Command::AddClip {
                    media_id: clip.media_id.clone(),
                    track_id: lane.clone(),
                    // past the parts laid before it, whole, before it is cut and moved
                    start: timeline.duration() + clip.start,
                    ripple: false,
                }],
                Some(gesture),
            )?
            .ok_or_else(|| MobileError::Failed("The copy was not made.".to_owned()))?;
            copy_look(state, clip, &copy, gesture)?;
            let (head, tail) = (from - clip.start, clip.start + clip.duration - to);
            let mut commands = Vec::new();
            for (edge, delta) in [(TrimEdge::End, -tail), (TrimEdge::Start, head)] {
                if delta.abs() > 1e-6 {
                    commands.push(Command::TrimClip {
                        clip_id: copy.clone(),
                        edge,
                        delta,
                        ripple: false,
                    });
                }
            }
            commands.push(Command::MoveClips {
                moves: vec![concat_project::commands::ClipMove {
                    clip_id: copy.clone(),
                    track_id: lane.clone(),
                    start: from,
                }],
            });
            commands.push(
                serde_json::from_value(json!({
                    "op": "updateClip",
                    "clipId": copy,
                    "patch": {"volume": 0.0, "muted": true, "fadeIn": 0.0, "fadeOut": 0.0},
                }))
                .map_err(|error| MobileError::Failed(error.to_string()))?,
            );
            commands.push(Command::SetClipCutout {
                clip_id: copy.clone(),
                cutout: Some(Cutout {
                    mode: CutoutMode::Auto,
                    subject: Subject::Person,
                    feather: 0.002,
                    strokes: Vec::new(),
                }),
            });
            Self::apply_all(state, commands, Some(gesture))?;
            if !media.contains(&clip.media_id) {
                media.push(clip.media_id.clone());
            }
            copies.push(copy);
        }
        Ok((copies, media))
    }
}

#[cfg(test)]
mod tests {
    use super::joined;

    #[test]
    fn captions_close_together_share_a_copy() {
        let spans = joined(vec![
            (4.0, 5.0),
            (0.0, 1.0),
            (1.2, 2.0),
            (8.0, 9.0),
            (4.5, 4.8),
        ]);
        assert_eq!(spans, [(0.0, 2.0), (4.0, 5.0), (8.0, 9.0)]);
    }
}
