package hu.qtika.lebegoko;

import android.app.Activity;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;

public class MainActivity extends Activity implements SensorEventListener, GameView.Listener {

    private static final float FULL_TILT = (float) Math.toRadians(20);
    private static final float DEAD = 0.06f;

    private SensorManager sensors;
    private Sensor sensor;
    private GameView view;
    private SharedPreferences prefs;
    private SoundPool sounds;
    private int sDrop, sHit, sOver, sHeart;
    private final float[] rot = new float[9];
    private float roll, pitch, roll0, pitch0;
    private boolean hasReading, calibrate = true;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        prefs = getSharedPreferences("jatek", MODE_PRIVATE);
        view = new GameView(this, this);
        view.best = prefs.getInt("rekord", 0);
        setContentView(view);

        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensors != null) {
            // Giroszkóp + gyorsulásmérő együtt: gyors és nem csúszik el
            sensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (sensor == null) sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
        view.tiltOk = sensor != null;

        sounds = new SoundPool.Builder().setMaxStreams(4).build();
        sDrop = sounds.load(this, R.raw.csepp, 1);
        sHit = sounds.load(this, R.raw.koppan, 1);
        sOver = sounds.load(this, R.raw.vege, 1);
        sHeart = sounds.load(this, R.raw.sziv, 1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sensor != null) sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        view.invalidate();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensor != null) sensors.unregisterListener(this);
        view.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        sounds.release();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        } else {
            view.pause();
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float ux, uy, uz; // a "felfelé" irány a telefon saját tengelyein
        if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            float n = (float) Math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]);
            if (n < 1f) return;
            ux = e.values[0] / n;
            uy = e.values[1] / n;
            uz = e.values[2] / n;
        } else {
            SensorManager.getRotationMatrixFromVector(rot, e.values);
            ux = rot[6];
            uy = rot[7];
            uz = rot[8];
        }
        float r = (float) Math.asin(Math.max(-1f, Math.min(1f, -ux)));
        float q = (float) Math.atan2(uy, uz);
        float k = !hasReading ? 1f : e.sensor.getType() == Sensor.TYPE_ACCELEROMETER ? 0.25f : 0.6f;
        roll += (r - roll) * k;
        pitch += wrap(q - pitch) * k;
        hasReading = true;
        if (calibrate) {
            roll0 = roll;
            pitch0 = pitch;
            calibrate = false;
        }
        view.tiltX = curve((roll - roll0) / FULL_TILT);
        view.tiltY = curve(wrap(pitch0 - pitch) / FULL_TILT);
    }

    private static float wrap(float a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    private static float curve(float v) {
        float a = Math.min(1f, Math.max(0f, Math.abs(v) - DEAD) / (1f - DEAD));
        return Math.signum(v) * a;
    }

    @Override
    public void onAccuracyChanged(Sensor s, int accuracy) {
    }

    @Override
    public void onCalibrate() {
        calibrate = true;
    }

    @Override
    public void onEvents(int ev) {
        if ((ev & Game.EV_DROP) != 0) play(sDrop, 0.5f);
        if ((ev & Game.EV_HEART) != 0) play(sHeart, 0.7f);
        if ((ev & Game.EV_HIT) != 0) {
            play((ev & Game.EV_OVER) != 0 ? sOver : sHit, 0.9f);
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    }

    private void play(int id, float volume) {
        sounds.play(id, volume, volume, 1, 0, 1f);
    }

    @Override
    public void onGameOver(int best) {
        prefs.edit().putInt("rekord", best).apply();
    }
}
