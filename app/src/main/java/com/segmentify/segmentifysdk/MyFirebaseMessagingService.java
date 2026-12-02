package com.segmentify.segmentifysdk;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.segmentify.segmentifyandroidsdk.SegmentifyManager;
import com.segmentify.segmentifyandroidsdk.model.SegmentifyPushPayload;
import com.segmentify.segmentifyandroidsdk.utils.LogSanitizer;
import com.segmentify.segmentifyandroidsdk.utils.PushInteraction;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MyFirebaseMessagingService extends FirebaseMessagingService {

    private static final String TAG = "MyFirebaseMsgService";
    // Loads notification images off the main thread
    private static final ExecutorService IMAGE_EXECUTOR = Executors.newSingleThreadExecutor();

    @Override
    public void onMessageReceived(RemoteMessage remoteMessage) {
        Log.d(TAG, "From: " + remoteMessage.getFrom());

        if (!remoteMessage.getData().isEmpty()) {
            Log.d(TAG, "Message data payload: " + LogSanitizer.sanitize(String.valueOf(withoutContent(remoteMessage.getData()))));

            SegmentifyPushPayload payload = SegmentifyPushPayload.from(remoteMessage.getData());

            if (!payload.getTitle().isEmpty() || !payload.getMessage().isEmpty()) {
                sendNotification(payload.getMessage(), payload.getTitle(), payload.getTargetUrl(), payload.getImage(), payload.getIcon(), payload.getInstanceId(), referenceIds(payload));
            }

            // Sends VIEW with instanceId and the reference ids (if the push has an instanceId)
            SegmentifyManager.INSTANCE.handlePushReceived(payload);
        }
    }

    @Override
    public void onNewToken(@NonNull String token) {
        Log.d(TAG, "Refreshed token: " + LogSanitizer.mask(token));
        sendRegistrationToServer(token);
    }

    private void scheduleJob() {
        OneTimeWorkRequest work = new OneTimeWorkRequest.Builder(MyWorker.class).build();
        WorkManager.getInstance(this).beginWith(work).enqueue();
    }

    private void handleNow() {
        Log.d(TAG, "Short lived task is done.");
    }

    private void sendRegistrationToServer(String token) {
        // TODO: Implement this method to send token to your app server.
    }

    // The notification text can hold an OTP code or other personal data: log the payload without it
    private static Map<String, String> withoutContent(Map<String, String> data) {
        Map<String, String> copy = new HashMap<>(data);
        for (String key : new String[]{"title", "message", "body"}) {
            if (copy.containsKey(key)) {
                copy.put(key, LogSanitizer.REDACTED);
            }
        }
        return copy;
    }

    // Reference ids the CLICK must send back (correlationId, mccCampaignId, notificationId, subscriptionId, userId)
    private static Map<String, String> referenceIds(SegmentifyPushPayload payload) {
        Map<String, String> ids = new HashMap<>();
        ids.put(PushInteraction.CORRELATION_ID_KEY, payload.getCorrelationId());
        ids.put(PushInteraction.MCC_CAMPAIGN_ID_KEY, payload.getMccCampaignId());
        ids.put(PushInteraction.NOTIFICATION_ID_KEY, payload.getNotificationId());
        ids.put(PushInteraction.SUBSCRIPTION_ID_KEY, payload.getSubscriptionId());
        ids.put(PushInteraction.USER_ID_KEY, payload.getUserId());
        return ids;
    }

    private void sendNotification(String messageBody, String title, String deepLink, String image, String icon, String instanceId, Map<String, String> referenceIds) {
        // Load images on background thread to avoid NetworkOnMainThreadException
        IMAGE_EXECUTOR.execute(() -> {
            try {
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);

                if (deepLink != null && !deepLink.isEmpty()) {
                    intent.putExtra("deeplink", deepLink);
                }

                if (image != null && !image.isEmpty()) {
                    intent.putExtra("pushimage", image);
                }

                if (instanceId != null && !instanceId.isEmpty()) {
                    intent.putExtra("instanceId", instanceId);
                }

                for (Map.Entry<String, String> id : referenceIds.entrySet()) {
                    if (id.getValue() != null) {
                        intent.putExtra(id.getKey(), id.getValue());
                    }
                }

                int requestCode = (int) System.currentTimeMillis();

                int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
                PendingIntent pendingIntent = PendingIntent.getActivity(this, requestCode, intent, flags);

                String channelId = "segmentify_push_channel_v2";

                Uri defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);

                NotificationCompat.Builder notificationBuilder =
                        new NotificationCompat.Builder(this, channelId)
                                .setSmallIcon(R.mipmap.ic_launcher)
                                .setContentTitle(title != null ? title : "Notification")
                                .setContentText(messageBody)
                                .setAutoCancel(true)
                                .setSound(defaultSoundUri)
                                .setContentIntent(pendingIntent)
                                .setPriority(NotificationCompat.PRIORITY_HIGH);

                Bitmap iconBitmap = null;
                if (icon != null && !icon.isEmpty()) {
                    iconBitmap = getBitmapFromUrl(icon);
                    if (iconBitmap != null) {
                        notificationBuilder.setLargeIcon(iconBitmap);
                        Log.d(TAG, "Icon loaded successfully from: " + icon);
                    } else {
                        Log.e(TAG, "Failed to load icon from: " + icon);
                    }
                }

                if (image != null && !image.isEmpty()) {
                    Bitmap imageBitmap = getBitmapFromUrl(image);
                    if (imageBitmap != null) {
                        NotificationCompat.BigPictureStyle bigPictureStyle = new NotificationCompat.BigPictureStyle()
                                .bigPicture(imageBitmap);
                        if (iconBitmap != null) {
                            bigPictureStyle.bigLargeIcon(iconBitmap);
                        }
                        notificationBuilder.setStyle(bigPictureStyle);
                        Log.d(TAG, "Image loaded successfully from: " + image);
                    } else {
                        Log.e(TAG, "Failed to load image from: " + image);
                    }
                }

                NotificationManager notificationManager =
                        (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    NotificationChannel channel = new NotificationChannel(
                            channelId,
                            "Segmentify Bildirimleri",
                            NotificationManager.IMPORTANCE_HIGH
                    );
                    channel.setDescription("Uygulama bildirimleri");
                    channel.enableVibration(true);
                    notificationManager.createNotificationChannel(channel);
                }
                notificationManager.notify(requestCode, notificationBuilder.build());
                Log.d(TAG, "Bildirim oluşturma komutu gönderildi. ID: " + requestCode);
            } catch (Exception e) {
                Log.e(TAG, "Bildirim oluşturulurken hata: " + e.getMessage());
                e.printStackTrace();
            }
        });
    }

    private Bitmap getBitmapFromUrl(String imageUrl) {
        try {
            URL url = new URL(imageUrl);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setDoInput(true);
            connection.connect();
            InputStream input = connection.getInputStream();
            return BitmapFactory.decodeStream(input);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }


    public static class MyWorker extends Worker {
        public MyWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
            super(context, workerParams);
        }

        @NonNull
        @Override
        public Result doWork() {
            return Result.success();
        }
    }
}
