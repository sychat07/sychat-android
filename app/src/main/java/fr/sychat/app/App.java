package fr.sychat.app;

import android.app.Application;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;

public class App extends Application {
    static boolean push;

    @Override
    public void onCreate() {
        super.onCreate();
        if (PushConfig.APP_ID.isEmpty()) return;
        FirebaseApp.initializeApp(this, new FirebaseOptions.Builder()
                .setApplicationId(PushConfig.APP_ID)
                .setApiKey(PushConfig.API_KEY)
                .setProjectId(PushConfig.PROJECT_ID)
                .setGcmSenderId(PushConfig.SENDER_ID)
                .build());
        push = true;
    }
}
