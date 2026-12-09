package com.glasspanel.app

import android.service.notification.NotificationListenerService

/** Empty on purpose. Having notification access lets Glass Panel read the active media session (title, artist, play state). */
class MediaListener : NotificationListenerService()
