package com.gprayer.app.core

import com.gprayer.app.R

/**
 * The live stations the radio tab offers. Every URL was checked by hand: it answers
 * 200 with an audio stream, so nothing here is guessed.
 */
data class RadioStation(
    val key: String,
    val nameRes: Int,
    val detailRes: Int,
    val urls: List<String>
)

object RadioStations {

    val all: List<RadioStation> = listOf(
        RadioStation(
            "cairo",
            R.string.radio_cairo,
            R.string.radio_cairo_detail,
            listOf(
                "https://stream.radiojar.com/8s5u5tpdtwzuv",
                "https://n02.radiojar.com/8s5u5tpdtwzuv",
                "https://qurango.net/radio/tarateel"
            )
        ),
        RadioStation(
            "makkah",
            R.string.radio_makkah,
            R.string.radio_makkah_detail,
            listOf(
                "https://stream.radiojar.com/0tpy1h0kxtzuv",
                "https://n12.radiojar.com/0tpy1h0kxtzuv",
                "https://qurango.net/radio/mix"
            )
        ),
        RadioStation(
            "roqya",
            R.string.radio_roqya,
            R.string.radio_roqya_detail,
            listOf(
                "https://qurango.net/radio/roqiah",
                "https://backup.qurango.net/radio/roqiah",
                "https://radio.xecod.com/station/roqya"
            )
        ),
        RadioStation(
            "sunnah",
            R.string.radio_sunnah,
            R.string.radio_sunnah_detail,
            listOf(
                "https://radiosunna.radioca.st/stream"
            )
        )
    )

    fun byKey(key: String?): RadioStation? = all.firstOrNull { it.key == key }
}
