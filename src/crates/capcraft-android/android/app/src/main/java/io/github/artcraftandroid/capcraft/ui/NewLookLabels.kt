package io.github.artcraftandroid.capcraft.ui

import io.github.artcraftandroid.capcraft.R

/** Names of the looks added in 0.1.5, by package id. */
internal fun newLookName(id: String): Int? = when (id) {
    "capcraft.true-skin" -> R.string.look_true_skin
    "capcraft.ebony-glow" -> R.string.look_ebony_glow
    "capcraft.sun-kissed" -> R.string.look_sun_kissed
    "capcraft.studio-portrait" -> R.string.look_studio_portrait
    "capcraft.open-road" -> R.string.look_open_road
    "capcraft.overcast" -> R.string.look_overcast
    "capcraft.harvest" -> R.string.look_harvest
    "capcraft.soft-negative" -> R.string.look_soft_negative
    "capcraft.slide-film" -> R.string.look_slide_film
    "capcraft.tungsten-film" -> R.string.look_tungsten_film
    "capcraft.barbecue" -> R.string.look_barbecue
    "capcraft.fresh-salad" -> R.string.look_fresh_salad
    "capcraft.white-sand" -> R.string.look_white_sand
    "capcraft.waterfall" -> R.string.look_waterfall
    "capcraft.rainforest" -> R.string.look_rainforest
    "capcraft.big-sky" -> R.string.look_big_sky
    "capcraft.night-out" -> R.string.look_night_out
    "capcraft.stage-lights" -> R.string.look_stage_lights
    "capcraft.candlelight" -> R.string.look_candlelight
    "capcraft.faded-postcard" -> R.string.look_faded_postcard
    "capcraft.street-mono" -> R.string.look_street_mono
    "capcraft.clear-day" -> R.string.look_clear_day
    "capcraft.mango" -> R.string.look_mango
    "capcraft.sea-breeze" -> R.string.look_sea_breeze
    "capcraft.ink-spread" -> R.string.look_ink_spread
    "capcraft.paper-tear" -> R.string.look_paper_tear
    "capcraft.page-turn" -> R.string.look_page_turn
    "capcraft.burn-through" -> R.string.look_burn_through
    "capcraft.portal" -> R.string.look_portal
    "capcraft.glass-shatter" -> R.string.look_glass_shatter
    "capcraft.camera-rush" -> R.string.look_camera_rush
    "capcraft.flip-panels" -> R.string.look_flip_panels
    "capcraft.elastic-zoom" -> R.string.look_elastic_zoom
    "capcraft.spin-blur" -> R.string.look_spin_blur
    "capcraft.data-sweep" -> R.string.look_data_sweep
    "capcraft.hexagons" -> R.string.look_hexagons
    "capcraft.color-stripes" -> R.string.look_color_stripes
    "capcraft.tv-off" -> R.string.look_tv_off
    "capcraft.fog" -> R.string.look_fog
    "capcraft.embers" -> R.string.look_embers
    "capcraft.lightning" -> R.string.look_lightning
    "capcraft.cherry-petals" -> R.string.look_cherry_petals
    "capcraft.aurora" -> R.string.look_aurora
    "capcraft.gold-dust" -> R.string.look_gold_dust
    "capcraft.bokeh" -> R.string.look_bokeh
    "capcraft.sun-rays" -> R.string.look_sun_rays
    "capcraft.fireworks" -> R.string.look_fireworks
    "capcraft.hologram" -> R.string.look_hologram
    "capcraft.code-rain" -> R.string.look_code_rain
    "capcraft.night-vision" -> R.string.look_night_vision
    "capcraft.thermal" -> R.string.look_thermal
    "capcraft.speed-lines" -> R.string.look_speed_lines
    "capcraft.pencil-sketch" -> R.string.look_pencil_sketch
    "capcraft.miniature" -> R.string.look_miniature
    "capcraft.shockwave" -> R.string.look_shockwave
    "capcraft.wet-glass" -> R.string.look_wet_glass
    else -> null
}

/** Their categories, knobs and options that no other look has. */
internal fun newLookLabel(label: String): Int? = when (label) {
    "Paper" -> R.string.look_label_paper
    "Tech" -> R.string.look_label_tech
    "Glass" -> R.string.look_label_glass
    "Liquid" -> R.string.look_label_liquid
    "Embers" -> R.string.look_label_embers
    "Palette" -> R.string.look_label_palette
    "Sunset" -> R.string.look_label_sunset
    "Neon" -> R.string.look_label_neon
    "Ocean" -> R.string.look_label_ocean
    "Pastel" -> R.string.look_label_pastel
    "Streak Length" -> R.string.look_label_streak_length
    "Bounce" -> R.string.look_label_bounce
    "Shake" -> R.string.look_label_shake
    "Pieces" -> R.string.look_label_pieces
    "Curl" -> R.string.look_label_curl
    "Torn Edge" -> R.string.look_label_torn_edge
    "Color" -> R.string.look_label_color
    "Orange" -> R.string.look_label_orange
    "Purple" -> R.string.look_label_purple
    "Clockwise" -> R.string.look_label_clockwise
    "Counterclockwise" -> R.string.look_label_counterclockwise
    "Clear Centre" -> R.string.look_label_clear_centre
    "Detail" -> R.string.look_label_detail
    "Focus Position" -> R.string.look_label_focus_position
    "Focus Width" -> R.string.look_label_focus_width
    "Frequency" -> R.string.look_label_frequency
    "Position" -> R.string.look_label_position
    else -> null
}
