package hu.qtika.gyrograph;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

public class GyroView extends View {

    private static final int N = 400;
    private static final int[] COLORS = {0xFFFF5252, 0xFF69F0AE, 0xFF40C4FF};
    private static final String[] NAMES = {"X", "Y", "Z"};
    private static final String[] AXIS_DESC = {"bólintás", "billentés", "forgatás"};

    private final float[][] buf = new float[3][N];
    private int head = 0;
    private int count = 0;
    private final float[] cur = new float[3];
    private final float[] angle = new float[3];
    private float scale = 1f;
    private boolean hasSensor = true;

    private final float d;
    private final Paint bg = new Paint();
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dialBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint title = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint small = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint[] line = new Paint[3];
    private final Paint[] fill = new Paint[3];
    private final Paint[] sector = new Paint[3];
    private final Path path = new Path();
    private final RectF rect = new RectF();

    public GyroView(Context context) {
        super(context);
        d = context.getResources().getDisplayMetrics().density;
        bg.setColor(0xFF101820);
        grid.setColor(0xFF2A3440);
        grid.setStrokeWidth(1f * d);
        axis.setColor(0xFF55606C);
        axis.setStrokeWidth(1.5f * d);
        dialBg.setColor(0xFF1A2430);
        ring.setColor(0xFF55606C);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1.5f * d);
        title.setColor(0xFFFFFFFF);
        title.setTextSize(22f * d);
        title.setFakeBoldText(true);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(18f * d);
        small.setColor(0xFF9AA5B1);
        small.setTextSize(12f * d);
        for (int i = 0; i < 3; i++) {
            line[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            line[i].setColor(COLORS[i]);
            line[i].setStyle(Paint.Style.STROKE);
            line[i].setStrokeWidth(2.5f * d);
            line[i].setStrokeJoin(Paint.Join.ROUND);
            line[i].setStrokeCap(Paint.Cap.ROUND);
            fill[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill[i].setColor(COLORS[i]);
            fill[i].setStyle(Paint.Style.FILL);
            sector[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            sector[i].setColor((COLORS[i] & 0x00FFFFFF) | 0x55000000);
            sector[i].setStyle(Paint.Style.FILL);
        }
    }

    public void setHasSensor(boolean has) {
        hasSensor = has;
        invalidate();
    }

    public synchronized void add(float x, float y, float z, float dt) {
        cur[0] = x;
        cur[1] = y;
        cur[2] = z;
        for (int i = 0; i < 3; i++) {
            buf[i][head] = cur[i];
            angle[i] = wrap(angle[i] + (float) Math.toDegrees(cur[i] * dt));
        }
        head = (head + 1) % N;
        if (count < N) count++;
    }

    private static float wrap(float a) {
        while (a > 180f) a -= 360f;
        while (a < -180f) a += 360f;
        return a;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            synchronized (this) {
                angle[0] = 0f;
                angle[1] = 0f;
                angle[2] = 0f;
            }
            invalidate();
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected synchronized void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        c.drawRect(0, 0, w, h, bg);
        float pad = 16f * d;
        float topInset = 24f * d;

        c.drawText("Giroszkóp", pad, topInset + pad + 22f * d, title);
        small.setTextAlign(Paint.Align.RIGHT);
        c.drawText("szögsebesség (rad/s)", w - pad, topInset + pad + 20f * d, small);
        small.setTextAlign(Paint.Align.LEFT);

        if (!hasSensor) {
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText("Ebben a telefonban nincs giroszkóp.", w / 2f, h / 2f, text);
            text.setTextAlign(Paint.Align.LEFT);
            return;
        }

        // Aktuális értékek
        float valTop = topInset + pad + 60f * d;
        float colW = (w - 2 * pad) / 3f;
        for (int i = 0; i < 3; i++) {
            float x = pad + i * colW;
            c.drawCircle(x + 6f * d, valTop - 6f * d, 5f * d, fill[i]);
            c.drawText(NAMES[i], x + 16f * d, valTop, text);
            c.drawText(String.format(Locale.US, "%+.2f", cur[i]), x, valTop + 24f * d, text);
        }

        // Görgetett grafikon
        float gTop = valTop + 44f * d;
        float gBottom = h * 0.62f;
        float gLeft = pad;
        float gRight = w - pad;
        float mid = (gTop + gBottom) / 2f;
        float half = (gBottom - gTop) / 2f;

        float maxAbs = 0.5f;
        for (int i = 0; i < 3; i++) {
            for (int k = 0; k < count; k++) {
                float v = Math.abs(buf[i][k]);
                if (v > maxAbs) maxAbs = v;
            }
        }
        float target = maxAbs * 1.15f;
        scale += (target - scale) * (target > scale ? 0.5f : 0.03f);

        for (int g = -2; g <= 2; g++) {
            float y = mid - g * half / 2f;
            c.drawLine(gLeft, y, gRight, y, g == 0 ? axis : grid);
            if (g != 0) {
                c.drawText(String.format(Locale.US, "%+.1f", scale * g / 2f), gLeft + 4f * d, y - 4f * d, small);
            }
        }

        if (count > 1) {
            float step = (gRight - gLeft) / (N - 1);
            int start = count < N ? 0 : head;
            int offset = N - count;
            for (int i = 0; i < 3; i++) {
                path.reset();
                for (int k = 0; k < count; k++) {
                    int idx = (start + k) % N;
                    float x = gLeft + (offset + k) * step;
                    float y = mid - buf[i][idx] / scale * half;
                    if (k == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
                c.drawPath(path, line[i]);
            }
        }

        // Tárcsák: integrált elfordulás
        float dTop = gBottom + 30f * d;
        c.drawText("Elfordulás (fok)", pad, dTop, text);
        small.setTextAlign(Paint.Align.RIGHT);
        c.drawText("koppints a nullázáshoz", w - pad, dTop, small);
        small.setTextAlign(Paint.Align.LEFT);

        float dialAreaTop = dTop + 16f * d;
        float dialAreaBottom = h - pad - 48f * d;
        float r = Math.max(10f * d, Math.min(colW * 0.42f, (dialAreaBottom - dialAreaTop) / 2f));
        float cy = dialAreaTop + r + 4f * d;
        text.setTextAlign(Paint.Align.CENTER);
        small.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 3; i++) {
            float cx = pad + colW * i + colW / 2f;
            c.drawCircle(cx, cy, r, dialBg);
            c.drawCircle(cx, cy, r, ring);

            rect.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(rect, -90f, angle[i], true, sector[i]);

            double a = Math.toRadians(angle[i] - 90f);
            float nx = cx + (float) Math.cos(a) * r * 0.9f;
            float ny = cy + (float) Math.sin(a) * r * 0.9f;
            c.drawLine(cx, cy, nx, ny, line[i]);
            c.drawCircle(cx, cy, 4f * d, fill[i]);

            c.drawText(String.format(Locale.US, "%s  %+.0f°", NAMES[i], angle[i]), cx, cy + r + 24f * d, text);
            c.drawText(AXIS_DESC[i], cx, cy + r + 42f * d, small);
        }
        text.setTextAlign(Paint.Align.LEFT);
        small.setTextAlign(Paint.Align.LEFT);
    }
}
