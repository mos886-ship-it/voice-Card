package com.example.voiceai.talkcore

data class LocationDraft(val latitude: Double, val longitude: Double, val label: String = "") {
    val valid get() = latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0 && label.length <= 120
    companion object {
        fun parse(latitude: String, longitude: String, label: String = ""): LocationDraft? {
            val lat = latitude.trim().toDoubleOrNull() ?: return null
            val lon = longitude.trim().toDoubleOrNull() ?: return null
            return LocationDraft(lat, lon, label.trim()).takeIf { it.valid }
        }
    }
}
