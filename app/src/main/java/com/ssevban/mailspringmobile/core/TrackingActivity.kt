package com.ssevban.mailspringmobile.core

import org.json.JSONObject

data class TrackingEvent(val timestamp: Long, val recipient: String, val url: String?)

data class TrackedMessage(
    val headerMessageId: String,
    val opens: List<TrackingEvent>,
    val clicks: List<TrackingEvent>,
    val linkCount: Int,
) {
    val lastActivity: Long get() = (opens + clicks).maxOfOrNull { it.timestamp } ?: 0
}

/** Groups the open-tracking and link-tracking metadata of an account by message. */
object TrackingActivity {
    fun fromMetadata(objects: List<JSONObject>): List<TrackedMessage> {
        val opens = mutableMapOf<String, MutableList<TrackingEvent>>()
        val clicks = mutableMapOf<String, MutableList<TrackingEvent>>()
        val linkCounts = mutableMapOf<String, Int>()

        for (obj in objects) {
            val value = obj.optJSONObject("value") ?: continue
            val uid = value.optString("uid")
            if (uid.isEmpty()) continue
            when (obj.optString("plugin_id")) {
                OPEN_TRACKING_PLUGIN -> {
                    val list = opens.getOrPut(uid) { mutableListOf() }
                    val data = value.optJSONArray("open_data") ?: continue
                    for (i in 0 until data.length()) {
                        val e = data.getJSONObject(i)
                        list += TrackingEvent(e.optDouble("timestamp").toLong(), e.optString("recipient"), null)
                    }
                }
                LINK_TRACKING_PLUGIN -> {
                    val list = clicks.getOrPut(uid) { mutableListOf() }
                    val links = value.optJSONArray("links") ?: continue
                    linkCounts[uid] = links.length()
                    for (l in 0 until links.length()) {
                        val link = links.getJSONObject(l)
                        val data = link.optJSONArray("click_data") ?: continue
                        for (i in 0 until data.length()) {
                            val e = data.getJSONObject(i)
                            list += TrackingEvent(e.optDouble("timestamp").toLong(), e.optString("recipient"), link.optString("url"))
                        }
                    }
                }
            }
        }

        return (opens.keys + clicks.keys).map { uid ->
            TrackedMessage(
                headerMessageId = uid,
                opens = opens[uid].orEmpty().sortedByDescending { it.timestamp },
                clicks = clicks[uid].orEmpty().sortedByDescending { it.timestamp },
                linkCount = linkCounts[uid] ?: 0,
            )
        }.sortedByDescending { it.lastActivity }
    }
}
