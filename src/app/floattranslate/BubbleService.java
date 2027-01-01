package app.floattranslate;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;

import java.io.IOException;

public class BubbleService extends Service {
    private static final String STOP = "stop";
    static boolean running;
    private WindowManager windows;
    private View bubble;

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, notification());
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return;
        }
        windows = getSystemService(WindowManager.class);
        showBubble();
        running = true;
        new Thread(() -> {
            try {
                Offline.nativeScript(getApplicationContext());
            } catch (IOException notReady) {
                // the popup tells what is wrong
            }
        }).start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) stopSelf();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (bubble != null) windows.removeView(bubble);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Intent popup() {
        return new Intent(this, PopupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private Notification notification() {
        NotificationChannel channel =
                new NotificationChannel("bubble", getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        PendingIntent open = PendingIntent.getActivity(this, 0, popup(), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(
                this, 0, new Intent(this, BubbleService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "bubble")
                .setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle(getString(R.string.running))
                .setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, getString(R.string.stop), stop).build())
                .build();
    }

    private void showBubble() {
        int size = (int) (52 * getResources().getDisplayMetrics().density);
        WindowManager.LayoutParams at = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.START;
        at.y = size * 4;

        ImageView view = new ImageView(this);
        view.setImageResource(R.drawable.icon);
        view.setContentDescription(getString(R.string.bubble));
        view.setOnClickListener(v -> startActivity(popup()));
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        view.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = at.x;
                        startY = at.y;
                        dragging = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.hypot(dx, dy) > slop) dragging = true;
                        if (dragging) {
                            DisplayMetrics screen = getResources().getDisplayMetrics();
                            at.x = Math.max(0, Math.min(screen.widthPixels - size, startX + (int) dx));
                            at.y = Math.max(0, Math.min(screen.heightPixels - size, startY + (int) dy));
                            windows.updateViewLayout(v, at);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!dragging) v.performClick();
                        break;
                }
                return true;
            }
        });
        windows.addView(view, at);
        bubble = view;
    }
}
