package io.github.artcraftandroid.capcraft.ui

import android.content.Context
import io.github.artcraftandroid.capcraft.R

/** Resolves labels from built-in menus without rewriting their internal values. */
internal fun builtinLabel(context: Context, label: String): String {
    val resource = when (label) {
        "Importing" -> R.string.media_importing
        "Downloading the voice" -> R.string.busy_voice_download
        "Making your video" -> R.string.busy_make_video
        "Reading aloud" -> R.string.busy_read_aloud
        "Reversing" -> R.string.busy_reversing
        "Add a clip first" -> R.string.ui_add_a_clip_first
        "Add overlay" -> R.string.ui_add_overlay
        "Add text" -> R.string.ui_add_text
        "Adjust" -> R.string.ui_adjust
        "adjust" -> R.string.ui_adjust
        "Adjust speed" -> R.string.ui_adjust_speed
        "Advanced" -> R.string.ui_advanced
        "advanced" -> R.string.ui_advanced
        "All" -> R.string.ui_all
        "All projects" -> R.string.ui_all_projects
        "Animations" -> R.string.ui_animations
        "Aspect ratio" -> R.string.ui_aspect_ratio
        "Audio" -> R.string.ui_audio
        "audio" -> R.string.ui_audio
        "Audio effects" -> R.string.ui_audio_effects
        "Audio tools" -> R.string.ui_audio_tools
        "Auto captions" -> R.string.auto_captions
        "Auto Captions" -> R.string.auto_captions
        "Auto enhance" -> R.string.ui_auto_enhance
        "Auto lyrics" -> R.string.auto_lyrics
        "Auto reframe" -> R.string.ui_auto_reframe
        "Auto removal" -> R.string.ui_auto_removal
        "Auto split" -> R.string.ui_auto_split
        "autocut" -> R.string.ui_autocut
        "AutoCut" -> R.string.ui_autocut
        "Back" -> R.string.ui_back
        "Background" -> R.string.ui_background
        "background" -> R.string.ui_background
        "basic" -> R.string.ui_basic
        "Basic" -> R.string.ui_basic
        "beats" -> R.string.ui_beats
        "Beats" -> R.string.ui_beats
        "Behind the person" -> R.string.behind_title
        "Blur" -> R.string.ui_blur
        "Body effects" -> R.string.ui_body_effects
        "Brighten a dark photo in one tap." -> R.string.ui_brighten_a_dark_photo_in_one_tap
        "Camera tracking" -> R.string.ui_camera_tracking
        "Caption templates" -> R.string.caption_templates
        "Captions" -> R.string.ui_captions
        "captions" -> R.string.ui_captions
        "Change BG" -> R.string.ui_change_bg
        "Chroma key" -> R.string.ui_chroma_key
        "Close" -> R.string.close
        "collage" -> R.string.ui_collage
        "Collage" -> R.string.ui_collage
        "Color" -> R.string.ui_color
        "Cover maker" -> R.string.ui_cover_maker
        "Crop" -> R.string.ui_crop
        "crop" -> R.string.ui_crop
        "Curve" -> R.string.ui_curve
        "curve" -> R.string.ui_curve
        "Custom removal" -> R.string.ui_custom_removal
        "delete" -> R.string.ui_delete
        "Delete" -> R.string.ui_delete
        "Deselect all" -> R.string.ui_deselect_all
        "Done" -> R.string.ui_done
        "draw" -> R.string.ui_draw
        "Draw" -> R.string.ui_draw
        "Duplicate" -> R.string.ui_duplicate
        "duplicate" -> R.string.ui_duplicate
        "edit" -> R.string.ui_edit
        "Edit" -> R.string.ui_edit
        "Canvas" -> R.string.dock_canvas
        "Position and size" -> R.string.dock_position
        "Edit captions" -> R.string.ui_edit_captions
        "effects" -> R.string.ui_effects
        "Effects" -> R.string.ui_effects
        "Enhance voice" -> R.string.ui_enhance_voice
        "Enter captions" -> R.string.ui_enter_captions
        "Export captions" -> R.string.ui_export_captions
        "extract" -> R.string.ui_extract
        "Extract" -> R.string.ui_extract
        "Extract audio" -> R.string.ui_extract_audio
        "fade" -> R.string.ui_fade
        "Fade" -> R.string.ui_fade
        "Filters" -> R.string.ui_filters
        "filters" -> R.string.ui_filters
        "Frame capture" -> R.string.ui_frame_capture
        "Freeze" -> R.string.ui_freeze
        "freeze" -> R.string.ui_freeze
        "Graphs" -> R.string.ui_graphs
        "graphs" -> R.string.ui_graphs
        "image" -> R.string.ui_image
        "Image" -> R.string.ui_image
        "Import captions" -> R.string.ui_import_captions
        "Isolate voice" -> R.string.ui_isolate_voice
        "Keep a still from a video as a photo." -> R.string.ui_keep_a_still_from_a_video_as_a_photo
        "Lasting text" -> R.string.ui_lasting_text
        "Lay two to nine photos or videos out together." -> R.string.ui_lay_two_to_nine_photos_or_videos_out_together
        "Layer" -> R.string.ui_layer
        "layer" -> R.string.ui_layer
        "Layers" -> R.string.ui_layers
        "Layout" -> R.string.ui_layout
        "Local" -> R.string.ui_local
        "Maintrack" -> R.string.ui_maintrack
        "Make a voice clearer and closer." -> R.string.ui_make_a_voice_clearer_and_closer
        "Mask" -> R.string.ui_mask
        "mask" -> R.string.ui_mask
        "Me" -> R.string.ui_me
        "Mirror" -> R.string.ui_mirror
        "mirror" -> R.string.ui_mirror
        "More" -> R.string.ui_more
        "Motion blur" -> R.string.ui_motion_blur
        "Move the playhead inside the clip to split it" -> R.string.ui_move_the_playhead_inside_the_clip_to_split_it
        "Moved to the Trash" -> R.string.ui_moved_to_the_trash
        "Multi-select" -> R.string.ui_multi_select
        "normal" -> R.string.ui_normal
        "Normal" -> R.string.ui_normal
        "object" -> R.string.ui_object
        "Object" -> R.string.ui_object
        "opacity" -> R.string.ui_opacity
        "Opacity" -> R.string.ui_opacity
        "Overlay" -> R.string.ui_overlay
        "overlay" -> R.string.ui_overlay
        "Photo" -> R.string.ui_photo
        "photo" -> R.string.ui_photo
        "Photo tools" -> R.string.ui_photo_tools
        "projects" -> R.string.ui_projects
        "Projects" -> R.string.ui_projects
        "Quiet the hiss and hum behind a voice." -> R.string.ui_quiet_the_hiss_and_hum_behind_a_voice
        "record" -> R.string.ui_record
        "Record" -> R.string.ui_record
        "Recover audio" -> R.string.ui_recover_audio
        "Reduce noise" -> R.string.ui_reduce_noise
        "relight" -> R.string.ui_relight
        "Relight" -> R.string.ui_relight
        "Remove background" -> R.string.ui_remove_background
        "Remove BG" -> R.string.ui_remove_bg
        "Rename" -> R.string.ui_rename
        "replace" -> R.string.ui_replace
        "Replace" -> R.string.ui_replace
        "Restored" -> R.string.ui_restored
        "Retouch" -> R.string.ui_retouch
        "retouch" -> R.string.ui_retouch
        "Reverse" -> R.string.ui_reverse
        "reverse" -> R.string.ui_reverse
        "rotate" -> R.string.ui_rotate
        "Rotate" -> R.string.ui_rotate
        "Search projects" -> R.string.ui_search_projects
        "Shoot and record" -> R.string.ui_shoot_and_record
        "Smart lighting" -> R.string.ui_smart_lighting
        "Sound FX" -> R.string.ui_sound_fx
        "sounds" -> R.string.ui_sounds
        "Sounds" -> R.string.ui_sounds
        "Speak over a video as it plays." -> R.string.ui_speak_over_a_video_as_it_plays
        "Speed" -> R.string.ui_speed
        "speed" -> R.string.ui_speed
        "Splice" -> R.string.ui_splice
        "Split" -> R.string.ui_split
        "split" -> R.string.ui_split
        "Stabilize" -> R.string.ui_stabilize
        "stabilize" -> R.string.ui_stabilize
        "stickers" -> R.string.ui_stickers
        "Stickers" -> R.string.ui_stickers
        "style" -> R.string.ui_style
        "Style" -> R.string.ui_style
        "Take a video's sound out as a clip of its own." -> R.string.ui_take_a_video_s_sound_out_as_a_clip_of_its_own
        "Text" -> R.string.ui_text
        "text" -> R.string.ui_text
        "Text template" -> R.string.ui_text_template
        "Text to audio" -> R.string.ui_text_to_audio
        "Text to speech" -> R.string.ui_text_to_speech
        "The text now shows for the whole video" -> R.string.ui_the_text_now_shows_for_the_whole_video
        "There is no camera app to record with" -> R.string.ui_there_is_no_camera_app_to_record_with
        "tracking" -> R.string.ui_tracking
        "Tracking" -> R.string.ui_tracking
        "transcript" -> R.string.ui_transcript
        "Transcript" -> R.string.ui_transcript
        "Transform" -> R.string.ui_transform
        "transform" -> R.string.ui_transform
        "Trash" -> R.string.ui_trash
        "Untitled" -> R.string.ui_untitled
        "video" -> R.string.ui_video
        "Video" -> R.string.ui_video
        "Video effects" -> R.string.ui_video_effects
        "Video quality" -> R.string.ui_video_quality
        "voice" -> R.string.ui_voice
        "volume" -> R.string.ui_volume
        "Volume" -> R.string.ui_volume
        // undo and redo steps (history.rs)
        "Add clip" -> R.string.ui_step_add_clip
        "Add effect" -> R.string.ui_step_add_effect
        "Add sticker" -> R.string.ui_step_add_sticker
        "Animation" -> R.string.ui_step_animation
        "Enhance" -> R.string.ui_step_enhance
        "Format" -> R.string.ui_step_format
        "Keyframe" -> R.string.ui_step_keyframe
        "Merge" -> R.string.ui_step_merge
        "Move" -> R.string.ui_step_move
        "Trim" -> R.string.ui_step_trim
        // the text panel
        "Templates" -> R.string.ui_templates
        "Fonts" -> R.string.ui_fonts
        "Styles" -> R.string.ui_styles
        "Bubbles" -> R.string.ui_bubbles
        "Trending" -> R.string.ui_trending
        "Bold" -> R.string.ui_kind_bold
        "Script" -> R.string.ui_kind_script
        "Labels" -> R.string.ui_kind_labels
        "Fun" -> R.string.ui_kind_fun
        "Classic" -> R.string.ui_kind_classic
        "Serif" -> R.string.ui_kind_serif
        "Glow" -> R.string.ui_glow
        "Outline" -> R.string.ui_outline
        "Gradient" -> R.string.ui_gradient
        "Comic" -> R.string.ui_comic
        "Stroke" -> R.string.ui_stroke
        "Shadow" -> R.string.ui_shadow
        "Spacing" -> R.string.ui_spacing
        "Bold italic" -> R.string.ui_bold_italic
        "Case" -> R.string.ui_case
        "Search fonts" -> R.string.ui_search_fonts
        "Search templates" -> R.string.ui_search_templates
        "Search effects" -> R.string.ui_search_effects
        "Search transitions" -> R.string.ui_search_transitions
        "Search sound effects" -> R.string.ui_search_sound_effects
        "Search stickers" -> R.string.ui_search_stickers
        else -> return label
    }
    return context.getString(resource)
}
