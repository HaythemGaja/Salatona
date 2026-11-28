package com.leo.salah;

import android.service.notification.NotificationListenerService;

/**
 * Empty notification listener. Its only job is to exist (and be granted
 * notification access by the user) so that MediaSessionManager will hand
 * this app the list of active media sessions — used to pause other apps'
 * playback while the athan plays. It reads no notification content.
 */
public class MediaListenerService extends NotificationListenerService {
}
