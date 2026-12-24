package io.github.artcraftandroid.capcraft.ui

import android.content.Context
import io.github.artcraftandroid.capcraft.R

/** Resource names for the built-in package IDs declared in concat-effects. */
internal fun catalogName(context: Context, id: String, fallback: String): String {
    val resource = when (id) {
        "concat.beat-pulse" -> R.string.forge_beat_pulse
        "concat.beat-shake" -> R.string.forge_beat_shake
        "concat.blinds" -> R.string.forge_blinds
        "concat.blur-frame" -> R.string.forge_blur_frame
        "concat.doors" -> R.string.forge_doors
        "concat.duotone" -> R.string.forge_duotone
        "concat.flash" -> R.string.forge_flash
        "concat.flash-transition" -> R.string.forge_flash_transition
        "concat.flicker" -> R.string.forge_flicker
        "concat.glitch" -> R.string.forge_glitch
        "concat.impact" -> R.string.forge_impact
        "concat.kaleidoscope" -> R.string.forge_kaleidoscope
        "concat.lens-flare" -> R.string.forge_lens_flare
        "concat.light-leak" -> R.string.forge_light_leak
        "concat.luma-wipe" -> R.string.forge_luma_wipe
        "concat.mirror" -> R.string.forge_mirror
        "concat.mosaic" -> R.string.forge_mosaic
        "concat.old-film" -> R.string.forge_old_film
        "concat.prism-shake" -> R.string.forge_prism_shake
        "concat.remove-black" -> R.string.forge_remove_black
        "concat.rgb-flash" -> R.string.forge_rgb_flash
        "concat.ripple" -> R.string.forge_ripple
        "concat.shake" -> R.string.forge_shake
        "concat.split-screen" -> R.string.forge_split_screen
        "concat.strobe" -> R.string.forge_strobe
        "concat.vhs-tracking" -> R.string.forge_vhs_tracking
        "concat.zoom-pulse" -> R.string.forge_zoom_pulse
        "capcraft.adjust-plus" -> R.string.catalog_name_more_adjustments
        "capcraft.air" -> R.string.catalog_name_air
        "capcraft.alien" -> R.string.catalog_name_alien
        "capcraft.arcade" -> R.string.catalog_name_arcade
        "capcraft.berry" -> R.string.catalog_name_berry
        "capcraft.blinds" -> R.string.catalog_name_blinds
        "capcraft.blink" -> R.string.catalog_name_blink
        "capcraft.blockbuster" -> R.string.catalog_name_blockbuster
        "capcraft.blue-hour" -> R.string.catalog_name_blue_hour
        "capcraft.blur-in" -> R.string.catalog_name_blur_in
        "capcraft.blur-out" -> R.string.catalog_name_blur_out
        "capcraft.broadcast" -> R.string.catalog_name_broadcast
        "capcraft.bubbles" -> R.string.catalog_name_bubbles
        "capcraft.camera-shake" -> R.string.catalog_name_camera_shake
        "capcraft.cave" -> R.string.catalog_name_cave
        "capcraft.chorus" -> R.string.catalog_name_chorus
        "capcraft.city-lights" -> R.string.catalog_name_city_lights
        "capcraft.clean-picture" -> R.string.catalog_name_reduce_image_noise
        "capcraft.close-down" -> R.string.catalog_name_close_down
        "capcraft.cold-future" -> R.string.catalog_name_cold_future
        "capcraft.comic-ink" -> R.string.catalog_name_comic_ink
        "capcraft.concert" -> R.string.catalog_name_concert
        "capcraft.confetti" -> R.string.catalog_name_confetti
        "capcraft.crisp" -> R.string.catalog_name_crisp
        "capcraft.crt" -> R.string.catalog_name_crt
        "capcraft.desert" -> R.string.catalog_name_desert
        "capcraft.diamond" -> R.string.catalog_name_diamond
        "capcraft.disco-lights" -> R.string.catalog_name_disco_lights
        "capcraft.doors" -> R.string.catalog_name_doors
        "capcraft.dream" -> R.string.catalog_name_dream
        "capcraft.dreamy" -> R.string.catalog_name_dreamy
        "capcraft.fade-black" -> R.string.catalog_name_fade_black
        "capcraft.fade-in" -> R.string.catalog_name_fade_in
        "capcraft.fade-out" -> R.string.catalog_name_fade_out
        "capcraft.fade-white" -> R.string.catalog_name_fade_white
        "capcraft.feather-edge" -> R.string.catalog_name_feather_edge
        "capcraft.flanger" -> R.string.catalog_name_flanger
        "capcraft.flash" -> R.string.catalog_name_flash
        "capcraft.flash-in" -> R.string.catalog_name_flash_in
        "capcraft.flash-out" -> R.string.catalog_name_flash_out
        "capcraft.flash-zoom" -> R.string.catalog_name_flash_zoom
        "capcraft.forest" -> R.string.catalog_name_forest
        "capcraft.fresh-air" -> R.string.catalog_name_fresh_air
        "capcraft.ghost" -> R.string.catalog_name_ghost
        "capcraft.glitch" -> R.string.catalog_name_glitch
        "capcraft.golden-noir" -> R.string.catalog_name_golden_noir
        "capcraft.gramophone" -> R.string.catalog_name_gramophone
        "capcraft.heart" -> R.string.catalog_name_heart
        "capcraft.hearts" -> R.string.catalog_name_hearts
        "capcraft.indie" -> R.string.catalog_name_indie
        "capcraft.ink" -> R.string.catalog_name_ink
        "capcraft.invert" -> R.string.catalog_name_invert
        "capcraft.iris-in" -> R.string.catalog_name_iris_in
        "capcraft.iris-out" -> R.string.catalog_name_iris_out
        "capcraft.kaleidoscope" -> R.string.catalog_name_kaleidoscope
        "capcraft.kid" -> R.string.catalog_name_kid
        "capcraft.latte" -> R.string.catalog_name_latte
        "capcraft.letterbox" -> R.string.catalog_name_letterbox
        "capcraft.light-leak" -> R.string.catalog_name_light_leak
        "capcraft.light-sweep" -> R.string.catalog_name_light_sweep
        "capcraft.mic-echo" -> R.string.catalog_name_mic_echo
        "capcraft.mirror" -> R.string.catalog_name_mirror
        "capcraft.monster" -> R.string.catalog_name_monster
        "capcraft.moonlight" -> R.string.catalog_name_moonlight
        "capcraft.muffled" -> R.string.catalog_name_muffled
        "capcraft.neon-edges" -> R.string.catalog_name_neon_edges
        "capcraft.neon-night" -> R.string.catalog_name_neon_night
        "capcraft.night-drive" -> R.string.catalog_name_night_drive
        "capcraft.old-film" -> R.string.catalog_name_old_film
        "capcraft.open-up" -> R.string.catalog_name_open_up
        "capcraft.orbit" -> R.string.catalog_name_orbit
        "capcraft.outline" -> R.string.catalog_name_outline_glow
        "capcraft.paper" -> R.string.catalog_name_paper
        "capcraft.pastel" -> R.string.catalog_name_pastel
        "capcraft.phaser" -> R.string.catalog_name_phaser
        "capcraft.porcelain" -> R.string.catalog_name_porcelain
        "capcraft.pull-in" -> R.string.catalog_name_pull_in
        "capcraft.pulse" -> R.string.catalog_name_pulse
        "capcraft.rain" -> R.string.catalog_name_rain
        "capcraft.rainbow" -> R.string.catalog_name_rainbow
        "capcraft.relight" -> R.string.catalog_name_relight
        "capcraft.retouch" -> R.string.catalog_name_retouch
        "capcraft.ripple" -> R.string.catalog_name_ripple
        "capcraft.roll" -> R.string.catalog_name_roll
        "capcraft.seaside" -> R.string.catalog_name_seaside
        "capcraft.shake" -> R.string.catalog_name_shake
        "capcraft.snow" -> R.string.catalog_name_snow
        "capcraft.soft-day" -> R.string.catalog_name_soft_day
        "capcraft.soft-mix" -> R.string.catalog_name_soft_mix
        "capcraft.soft-mono" -> R.string.catalog_name_soft_mono
        "capcraft.split" -> R.string.catalog_name_split
        "capcraft.split-screen" -> R.string.catalog_name_split_screen
        "capcraft.spotlight" -> R.string.catalog_name_spotlight
        "capcraft.squeeze" -> R.string.catalog_name_squeeze
        "capcraft.star" -> R.string.catalog_name_star
        "capcraft.straighten" -> R.string.catalog_name_straighten
        "capcraft.streetlamp" -> R.string.catalog_name_streetlamp
        "capcraft.sub-boost" -> R.string.catalog_name_sub_boost
        "capcraft.summer-98" -> R.string.catalog_name_summer_98
        "capcraft.sunset-glow" -> R.string.catalog_name_sunset_glow
        "capcraft.swing" -> R.string.catalog_name_swing
        "capcraft.swing-cut" -> R.string.catalog_name_swing
        "capcraft.text-curve" -> R.string.catalog_name_curved_text
        "capcraft.text-glow" -> R.string.catalog_name_text_glow
        "capcraft.text-outline" -> R.string.catalog_name_text_outline
        "capcraft.text-shadow" -> R.string.catalog_name_text_shadow
        "capcraft.thriller" -> R.string.catalog_name_thriller
        "capcraft.tremolo" -> R.string.catalog_name_tremolo
        "capcraft.tunnel" -> R.string.catalog_name_tunnel
        "capcraft.twinkle" -> R.string.catalog_name_twinkle
        "capcraft.velvet" -> R.string.catalog_name_velvet
        "capcraft.vhs" -> R.string.catalog_name_vhs
        "capcraft.vibrato" -> R.string.catalog_name_vibrato
        "capcraft.walkie-talkie" -> R.string.catalog_name_walkie_talkie
        "capcraft.warm" -> R.string.catalog_name_warm
        "capcraft.wave" -> R.string.catalog_name_wave
        "capcraft.wave-cut" -> R.string.catalog_name_wave
        "capcraft.western" -> R.string.catalog_name_western
        "capcraft.word-reveal" -> R.string.catalog_name_word_by_word
        "capcraft.zoom-away" -> R.string.catalog_name_zoom_away
        "capcraft.zoom-in" -> R.string.catalog_name_zoom_in
        "capcraft.zoom-out" -> R.string.catalog_name_zoom_out
        "concat.adjust" -> R.string.catalog_name_adjust
        "concat.autumn" -> R.string.catalog_name_autumn
        "concat.bass" -> R.string.catalog_name_bass
        "concat.bleach-bypass" -> R.string.catalog_name_bleach_bypass
        "concat.bloom-pulse" -> R.string.catalog_name_bloom_pulse
        "concat.blur-dissolve" -> R.string.catalog_name_blur_dissolve
        "concat.bright" -> R.string.catalog_name_bright
        "concat.bronze" -> R.string.catalog_name_bronze
        "concat.cathedral" -> R.string.catalog_name_cathedral
        "concat.chipmunk" -> R.string.catalog_name_chipmunk
        "concat.chroma-key" -> R.string.catalog_name_chroma_key
        "concat.chromatic-aberration" -> R.string.catalog_name_chromatic_aberration
        "concat.classic-chrome" -> R.string.catalog_name_classic_chrome
        "concat.clean" -> R.string.catalog_name_clean
        "concat.clock-wipe" -> R.string.catalog_name_clock_wipe
        "concat.cloudless-sky" -> R.string.catalog_name_cloudless_sky
        "concat.color-wheels" -> R.string.catalog_name_color_wheels
        "concat.contrast" -> R.string.catalog_name_contrast
        "concat.contrast-pop" -> R.string.catalog_name_contrast_pop
        "concat.cool" -> R.string.catalog_name_cool
        "concat.cool-blue" -> R.string.catalog_name_cool_blue
        "concat.corona" -> R.string.catalog_name_corona
        "concat.cube" -> R.string.catalog_name_cube
        "concat.curves" -> R.string.catalog_name_curves
        "concat.cyberpunk" -> R.string.catalog_name_cyberpunk
        "concat.daydream" -> R.string.catalog_name_daydream
        "concat.deep" -> R.string.catalog_name_deep
        "concat.delicious" -> R.string.catalog_name_delicious
        "concat.denoise" -> R.string.catalog_name_noise_reduction
        "concat.digicam" -> R.string.catalog_name_digicam
        "concat.dissolve" -> R.string.catalog_name_dissolve
        "concat.distorted" -> R.string.catalog_name_distorted
        "concat.dreamy" -> R.string.catalog_name_dreamy
        "concat.echo" -> R.string.catalog_name_echo
        "concat.enhance-voice" -> R.string.catalog_name_enhance_voice
        "concat.exposure" -> R.string.catalog_name_exposure
        "concat.fade-black" -> R.string.catalog_name_fade_to_black
        "concat.fade-white" -> R.string.catalog_name_fade_to_white
        "concat.fair" -> R.string.catalog_name_fair
        "concat.falling-dust" -> R.string.catalog_name_falling_dust
        "concat.film" -> R.string.catalog_name_film
        "concat.film-burn" -> R.string.catalog_name_film_burn
        "concat.film-grain" -> R.string.catalog_name_film_grain
        "concat.fisheye" -> R.string.catalog_name_fisheye
        "concat.fresh" -> R.string.catalog_name_fresh
        "concat.gaussian-blur" -> R.string.catalog_name_gaussian_blur
        "concat.glitch-transition" -> R.string.catalog_name_glitch
        "concat.glitch-warp" -> R.string.catalog_name_glitch_warp
        "concat.glow" -> R.string.catalog_name_glow
        "concat.golden-hour" -> R.string.catalog_name_golden_hour
        "concat.halation" -> R.string.catalog_name_halation
        "concat.halftone" -> R.string.catalog_name_halftone
        "concat.hall" -> R.string.catalog_name_hall
        "concat.high-contrast-mono" -> R.string.catalog_name_high_contrast_mono
        "concat.iris" -> R.string.catalog_name_iris
        "concat.ivory" -> R.string.catalog_name_ivory
        "concat.lagoon" -> R.string.catalog_name_lagoon
        "concat.landscape-pop" -> R.string.catalog_name_vivid_landscape
        "concat.light-leak-flash" -> R.string.catalog_name_light_leak_flash
        "concat.light-leak-transition" -> R.string.catalog_name_light_leak
        "concat.linear-wipe" -> R.string.catalog_name_linear_wipe
        "concat.lofi" -> R.string.catalog_name_lo_fi
        "concat.loudness" -> R.string.catalog_name_normalize_loudness
        "concat.luma-key" -> R.string.catalog_name_luma_key
        "concat.marquee" -> R.string.catalog_name_marquee
        "concat.mask" -> R.string.catalog_name_mask
        "concat.matcha" -> R.string.catalog_name_matcha
        "concat.megaphone" -> R.string.catalog_name_megaphone
        "concat.midnight" -> R.string.catalog_name_midnight
        "concat.milk" -> R.string.catalog_name_milk
        "concat.mono" -> R.string.catalog_name_mono
        "concat.moody" -> R.string.catalog_name_moody
        "concat.motion-blur" -> R.string.catalog_name_motion_blur
        "concat.natural" -> R.string.catalog_name_natural
        "concat.neon" -> R.string.catalog_name_neon
        "concat.night" -> R.string.catalog_name_night
        "concat.noir" -> R.string.catalog_name_noir
        "concat.peach" -> R.string.catalog_name_peach
        "concat.pink-fuzz" -> R.string.catalog_name_pink_fuzz
        "concat.pitch" -> R.string.catalog_name_pitch
        "concat.pixelate" -> R.string.catalog_name_pixelate
        "concat.plate" -> R.string.catalog_name_plate
        "concat.polaroid" -> R.string.catalog_name_polaroid
        "concat.posterize" -> R.string.catalog_name_posterize
        "concat.push" -> R.string.catalog_name_push
        "concat.radio" -> R.string.catalog_name_radio
        "concat.rain" -> R.string.catalog_name_rain
        "concat.retro-70s" -> R.string.catalog_name_retro_70s
        "concat.retro-cartoon" -> R.string.catalog_name_retro_cartoon
        "concat.rgb-split-wipe" -> R.string.catalog_name_rgb_split
        "concat.robot" -> R.string.catalog_name_robot
        "concat.room" -> R.string.catalog_name_room
        "concat.rosy" -> R.string.catalog_name_rosy
        "concat.sage" -> R.string.catalog_name_sage
        "concat.saturation" -> R.string.catalog_name_saturation
        "concat.sci-fi" -> R.string.catalog_name_sci_fi
        "concat.shape-wipe" -> R.string.catalog_name_shape_wipe
        "concat.sharpen" -> R.string.catalog_name_sharpen
        "concat.silver" -> R.string.catalog_name_silver
        "concat.slide" -> R.string.catalog_name_slide
        "concat.soft-light" -> R.string.catalog_name_soft_light
        "concat.spin" -> R.string.catalog_name_spin
        "concat.spooky" -> R.string.catalog_name_spooky
        "concat.stadium" -> R.string.catalog_name_stadium
        "concat.super-8" -> R.string.catalog_name_super_8
        "concat.sweet" -> R.string.catalog_name_sweet
        "concat.swirl" -> R.string.catalog_name_swirl
        "concat.teal-orange" -> R.string.catalog_name_teal_orange
        "concat.telephone" -> R.string.catalog_name_telephone
        "concat.treble" -> R.string.catalog_name_treble
        "concat.tropical" -> R.string.catalog_name_tropical
        "concat.umber" -> R.string.catalog_name_umber
        "concat.underwater" -> R.string.catalog_name_underwater
        "concat.vaporwave" -> R.string.catalog_name_vaporwave
        "concat.vhs" -> R.string.catalog_name_vhs
        "concat.vibrance" -> R.string.catalog_name_vibrance
        "concat.vignette" -> R.string.catalog_name_vignette
        "concat.vintage" -> R.string.catalog_name_vintage
        "concat.vinyl" -> R.string.catalog_name_vinyl
        "concat.vivid" -> R.string.catalog_name_vivid
        "concat.warm" -> R.string.catalog_name_warm
        "concat.whip-pan" -> R.string.catalog_name_whip_pan
        "concat.whisper" -> R.string.catalog_name_whisper
        "concat.white-balance" -> R.string.catalog_name_white_balance
        "concat.winter-cool" -> R.string.catalog_name_winter_cool
        "concat.zoom-blur" -> R.string.catalog_name_zoom_blur
        "concat.zoom-blur-transition" -> R.string.catalog_name_zoom_blur
        "concat.zoom-transition" -> R.string.catalog_name_zoom
        else -> newLookName(id) ?: return fallback
    }
    return context.getString(resource)
}

internal fun catalogCategory(context: Context, label: String): String {
    val resource = when (label) {
        "Flash" -> R.string.forge_category_flash
        "Shake" -> R.string.forge_category_shake
        "Split & Mirror" -> R.string.forge_category_split_mirror
        "Adjust" -> R.string.catalog_category_adjust
        "Basic" -> R.string.catalog_category_basic
        "Black & White" -> R.string.catalog_category_black_white
        "Blur" -> R.string.catalog_category_blur
        "Camera" -> R.string.catalog_category_camera
        "Celebrate" -> R.string.catalog_category_celebrate
        "Cinematic" -> R.string.catalog_category_cinematic
        "Clean" -> R.string.catalog_category_clean
        "Color" -> R.string.catalog_category_color
        "Comics" -> R.string.catalog_category_comics
        "Cutout" -> R.string.catalog_category_cutout
        "Dissolve" -> R.string.catalog_category_dissolve
        "Distort" -> R.string.catalog_category_distort
        "Dreamy" -> R.string.catalog_category_dreamy
        "Everyday" -> R.string.catalog_category_everyday
        "Film" -> R.string.catalog_category_film
        "Food" -> R.string.catalog_category_food
        "Glitch" -> R.string.catalog_category_glitch
        "Intro & Outro" -> R.string.catalog_category_intro_outro
        "Light" -> R.string.catalog_category_light
        "Love" -> R.string.catalog_category_love
        "Mask" -> R.string.catalog_category_mask
        "Motion" -> R.string.catalog_category_motion
        "Movies" -> R.string.catalog_category_movies
        "Nature" -> R.string.catalog_category_nature
        "Neon" -> R.string.catalog_category_neon
        "Night" -> R.string.catalog_category_night
        "Party" -> R.string.catalog_category_party
        "Portrait" -> R.string.catalog_category_portrait
        "Retro" -> R.string.catalog_category_retro
        "Scenery" -> R.string.catalog_category_scenery
        "Screen" -> R.string.catalog_category_screen
        "Slide" -> R.string.catalog_category_slide
        "Space" -> R.string.catalog_category_space
        "Sparkle" -> R.string.catalog_category_sparkle
        "Spin" -> R.string.catalog_category_spin
        "Split" -> R.string.catalog_category_split
        "Stylised" -> R.string.catalog_category_stylised
        "Stylize" -> R.string.catalog_category_stylize
        "Text" -> R.string.catalog_category_text
        "Texture" -> R.string.catalog_category_texture
        "Tone" -> R.string.catalog_category_tone
        "Vibe" -> R.string.catalog_category_vibe
        "Voice" -> R.string.catalog_category_voice
        "Wipe" -> R.string.catalog_category_wipe
        "Zoom" -> R.string.catalog_category_zoom
        else -> newLookLabel(label) ?: return builtinLabel(context, label)
    }
    return context.getString(resource)
}

internal fun catalogParameter(context: Context, label: String): String {
    val resource = when (label) {
        "Tempo" -> R.string.forge_parameter_tempo
        "Hit Length" -> R.string.forge_parameter_hit_length
        "Zoom Punch" -> R.string.forge_parameter_zoom_punch
        "Motion Blur" -> R.string.forge_parameter_motion_blur
        "Strips" -> R.string.forge_parameter_strips
        "Picture Size" -> R.string.forge_parameter_picture_size
        "Darken Background" -> R.string.forge_parameter_darken_background
        "Colour Split" -> R.string.forge_parameter_colour_split
        "Slices" -> R.string.forge_parameter_slices
        "Turn Speed" -> R.string.forge_parameter_turn_speed
        "Zoom" -> R.string.forge_parameter_zoom
        "Light X" -> R.string.forge_parameter_light_x
        "Light Y" -> R.string.forge_parameter_light_y
        "Order" -> R.string.forge_parameter_order
        "Mirror" -> R.string.forge_parameter_mirror
        "Tile Size" -> R.string.forge_parameter_tile_size
        "Scratches and Dust" -> R.string.forge_parameter_scratches_and_dust
        "Split" -> R.string.forge_parameter_split
        "Black level" -> R.string.forge_parameter_black_level
        "Style" -> R.string.forge_parameter_style
        "Tiles" -> R.string.forge_parameter_tiles
        "Gap" -> R.string.forge_parameter_gap
        "Gap Colour" -> R.string.forge_parameter_gap_colour
        "Wear" -> R.string.forge_parameter_wear
        "Rolling Band" -> R.string.forge_parameter_rolling_band
        "Across" -> R.string.catalog_knob_across
        "Age" -> R.string.catalog_knob_age
        "Air" -> R.string.catalog_knob_air
        "Amount" -> R.string.catalog_knob_amount
        "Angle" -> R.string.catalog_knob_angle
        "Bars" -> R.string.catalog_knob_bars
        "Beats a second" -> R.string.catalog_knob_beats_a_second
        "Bend" -> R.string.catalog_knob_bend
        "Bits" -> R.string.catalog_knob_bits
        "Blacks" -> R.string.catalog_knob_blacks
        "Bleed" -> R.string.catalog_knob_bleed
        "Blinks a second" -> R.string.catalog_knob_blinks_a_second
        "Blue" -> R.string.catalog_knob_blue
        "Blue hue" -> R.string.catalog_knob_blue_hue
        "Blue lightness" -> R.string.catalog_knob_blue_lightness
        "Blue saturation" -> R.string.catalog_knob_blue_saturation
        "Blur" -> R.string.catalog_knob_blur
        "Blush" -> R.string.catalog_knob_blush
        "Body" -> R.string.catalog_knob_body
        "Boost" -> R.string.catalog_knob_boost
        "Brighten" -> R.string.catalog_knob_brighten
        "Brightness" -> R.string.catalog_knob_brightness
        "Brilliance" -> R.string.catalog_knob_brilliance
        "Centre X" -> R.string.catalog_knob_centre_x
        "Centre Y" -> R.string.catalog_knob_centre_y
        "Chill" -> R.string.catalog_knob_chill
        "Clarity" -> R.string.catalog_knob_clarity
        "Colour" -> R.string.catalog_knob_colour
        "Colour filter" -> R.string.catalog_knob_colour_filter
        "Contrast" -> R.string.catalog_knob_contrast
        "Cool" -> R.string.catalog_knob_cool
        "Coolness" -> R.string.catalog_knob_coolness
        "Crush" -> R.string.catalog_knob_crush
        "Cyan hue" -> R.string.catalog_knob_cyan_hue
        "Cyan lightness" -> R.string.catalog_knob_cyan_lightness
        "Cyan saturation" -> R.string.catalog_knob_cyan_saturation
        "Darkness" -> R.string.catalog_knob_darkness
        "Decay" -> R.string.catalog_knob_decay
        "Delay" -> R.string.catalog_knob_delay
        "Depth" -> R.string.catalog_knob_depth
        "Dim behind" -> R.string.catalog_knob_dim_behind
        "Direction" -> R.string.catalog_knob_direction
        "Distance" -> R.string.catalog_knob_distance
        "Dot size" -> R.string.catalog_knob_dot_size
        "Down" -> R.string.catalog_knob_down
        "Dread" -> R.string.catalog_knob_dread
        "Drift" -> R.string.catalog_knob_drift
        "Drive" -> R.string.catalog_knob_drive
        "Duration" -> R.string.catalog_knob_duration
        "Dust" -> R.string.catalog_knob_dust
        "Even" -> R.string.catalog_knob_even
        "Exposure" -> R.string.catalog_knob_exposure
        "Fade" -> R.string.catalog_knob_fade
        "Feather" -> R.string.catalog_knob_feather
        "Fill light" -> R.string.catalog_knob_fill_light
        "Flash" -> R.string.catalog_knob_flash
        "Flashes a second" -> R.string.catalog_knob_flashes_a_second
        "Gain" -> R.string.catalog_knob_gain
        "Gamma" -> R.string.catalog_knob_gamma
        "Glow" -> R.string.catalog_knob_glow
        "Grain" -> R.string.catalog_knob_grain
        "Green" -> R.string.catalog_knob_green
        "Green hue" -> R.string.catalog_knob_green_hue
        "Green lightness" -> R.string.catalog_knob_green_lightness
        "Green saturation" -> R.string.catalog_knob_green_saturation
        "Greens" -> R.string.catalog_knob_greens
        "Haunt" -> R.string.catalog_knob_haunt
        "Haze" -> R.string.catalog_knob_haze
        "Heat" -> R.string.catalog_knob_heat
        "Height" -> R.string.catalog_knob_height
        "Highlights" -> R.string.catalog_knob_highlights
        "Hold" -> R.string.catalog_knob_hold
        "Ink" -> R.string.catalog_knob_ink
        "Intensity" -> R.string.catalog_knob_intensity
        "Invert" -> R.string.catalog_knob_invert
        "Karaoke" -> R.string.catalog_knob_karaoke
        "Key colour" -> R.string.catalog_knob_key_colour
        "Key light" -> R.string.catalog_knob_key_light
        "Length" -> R.string.catalog_knob_length
        "Levels" -> R.string.catalog_knob_levels
        "Lift" -> R.string.catalog_knob_lift
        "Light leak" -> R.string.catalog_knob_light_leak
        "Lights" -> R.string.catalog_knob_lights
        "Lines" -> R.string.catalog_knob_lines
        "Luma" -> R.string.catalog_knob_luma
        "Magenta hue" -> R.string.catalog_knob_magenta_hue
        "Magenta lightness" -> R.string.catalog_knob_magenta_lightness
        "Magenta saturation" -> R.string.catalog_knob_magenta_saturation
        "Matte" -> R.string.catalog_knob_matte
        "Mix" -> R.string.catalog_knob_mix
        "Muffle" -> R.string.catalog_knob_muffle
        "Noise" -> R.string.catalog_knob_noise
        "Opacity" -> R.string.catalog_knob_opacity
        "Orange hue" -> R.string.catalog_knob_orange_hue
        "Orange lightness" -> R.string.catalog_knob_orange_lightness
        "Orange saturation" -> R.string.catalog_knob_orange_saturation
        "Panels" -> R.string.catalog_knob_panels
        "Pitch" -> R.string.catalog_knob_pitch
        "Pop" -> R.string.catalog_knob_pop
        "Presence" -> R.string.catalog_knob_presence
        "Protect skin" -> R.string.catalog_knob_protect_skin
        "Punch" -> R.string.catalog_knob_punch
        "Purple hue" -> R.string.catalog_knob_purple_hue
        "Purple lightness" -> R.string.catalog_knob_purple_lightness
        "Purple saturation" -> R.string.catalog_knob_purple_saturation
        "Radius" -> R.string.catalog_knob_radius
        "Range" -> R.string.catalog_knob_range
        "Rate" -> R.string.catalog_knob_rate
        "Red" -> R.string.catalog_knob_red
        "Red hue" -> R.string.catalog_knob_red_hue
        "Red lightness" -> R.string.catalog_knob_red_lightness
        "Red saturation" -> R.string.catalog_knob_red_saturation
        "Rotation" -> R.string.catalog_knob_rotation
        "Round corners" -> R.string.catalog_knob_round_corners
        "Saturation" -> R.string.catalog_knob_saturation
        "Segments" -> R.string.catalog_knob_segments
        "Semitones" -> R.string.catalog_knob_semitones
        "Shade" -> R.string.catalog_knob_shade
        "Shadow" -> R.string.catalog_knob_shadow
        "Shadows" -> R.string.catalog_knob_shadows
        "Shape" -> R.string.catalog_knob_shape
        "Sharpen" -> R.string.catalog_knob_sharpen
        "Shift" -> R.string.catalog_knob_shift
        "Similarity" -> R.string.catalog_knob_similarity
        "Size" -> R.string.catalog_knob_size
        "Sky" -> R.string.catalog_knob_sky
        "Slats" -> R.string.catalog_knob_slats
        "Smooth" -> R.string.catalog_knob_smooth
        "Soften" -> R.string.catalog_knob_soften
        "Softness" -> R.string.catalog_knob_softness
        "Speed" -> R.string.catalog_knob_speed
        "Spill" -> R.string.catalog_knob_spill
        "Spot" -> R.string.catalog_knob_spot
        "Spread" -> R.string.catalog_knob_spread
        "Steps" -> R.string.catalog_knob_steps
        "Strength" -> R.string.catalog_knob_strength
        "Target" -> R.string.catalog_knob_target
        "Temperature" -> R.string.catalog_knob_temperature
        "Threshold" -> R.string.catalog_knob_threshold
        "Tint" -> R.string.catalog_knob_tint
        "Tone" -> R.string.catalog_knob_tone
        "Turn" -> R.string.catalog_knob_turn
        "Turns" -> R.string.catalog_knob_turns
        "Twist" -> R.string.catalog_knob_twist
        "Vignette" -> R.string.catalog_knob_vignette
        "Warmth" -> R.string.catalog_knob_warmth
        "Water" -> R.string.catalog_knob_water
        "Whites" -> R.string.catalog_knob_whites
        "Width" -> R.string.catalog_knob_width
        "Yellow hue" -> R.string.catalog_knob_yellow_hue
        "Yellow lightness" -> R.string.catalog_knob_yellow_lightness
        "Yellow saturation" -> R.string.catalog_knob_yellow_saturation
        else -> newLookLabel(label) ?: return builtinLabel(context, label)
    }
    return context.getString(resource)
}
