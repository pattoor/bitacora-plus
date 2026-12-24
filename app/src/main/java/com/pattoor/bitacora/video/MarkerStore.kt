package com.pattoor.bitacora.video

import java.util.Collections

class MarkerStore {
    private val markers = Collections.synchronizedList(mutableListOf<VideoMarker>())

    fun add(marker: VideoMarker) {
        require(marker.timestampMs >= 0) { "Marker timestamp cannot be negative" }
        markers += marker
    }

    fun snapshot(): List<VideoMarker> = synchronized(markers) {
        markers.sortedBy { it.timestampMs }
    }
}

