package com.samtuberr.autoeq

import android.service.notification.NotificationListenerService

/**
 * Deliberately empty: it never reads notifications. Android only lets an app list the active media
 * sessions (and so learn that Spotify is playing) if it owns an enabled notification listener.
 */
class MediaAccessService : NotificationListenerService() {
    override fun onListenerConnected() { EqService.listenerChanged() }
    override fun onListenerDisconnected() { EqService.listenerChanged() }
}
