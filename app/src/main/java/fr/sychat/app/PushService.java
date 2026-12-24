package fr.sychat.app;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

/** Le signal Firebase ne contient aucun message : l'application va les lire elle-même. */
public class PushService extends FirebaseMessagingService {
    @Override
    public void onMessageReceived(RemoteMessage message) {
        Runnable open = MainActivity.pushNow;
        if (MainActivity.visible && open != null) { open.run(); return; }
        try { Notifier.background(this); } catch (Exception ignored) { /* le passage périodique rattrapera */ }
    }
}
