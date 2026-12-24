package hu.qtika.lebegoko;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

public class GameView extends View {

    public interface Listener {
        void onCalibrate();
        void onEvents(int events);
        void onGameOver(int score);
    }

    private static final int FRAME = 300;
    private static final int COLS = 4;
    private static final int INK = 0xFF1B1D2A;
    // Égbolt fentről lefelé, ahogy a kő egyre magasabbra jut
    private static final int[][] SKY = {
            {0xFF17424A, 0xFF5E8F62},
            {0xFF2A2F66, 0xFFD9825B},
            {0xFF0C1030, 0xFF3C3A78},
            {0xFF3D78B8, 0xFFF6C98A},
    };

    public final Game game = new Game(System.nanoTime());
    public int best;
    public boolean newBest;
    public boolean tiltOk = true;
    public float tiltX, tiltY;

    private final Bitmap sheet;
    private final Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sky = new Paint();
    private final Paint sprite = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private long last;
    private float clock, face = 1f, faceTarget = 1f, stateAge, shake;
    private int skyKey = -1;
    private final int[] leaf = new int[2];

    public GameView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        sheet = BitmapFactory.decodeResource(getResources(), R.drawable.ko, o);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    public void pause() {
        if (game.state == Game.PLAY) setState(Game.PAUSED);
        last = 0;
    }

    private void setState(int s) {
        game.state = s;
        stateAge = 0f;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getAction();
        if (!tiltOk && game.state == Game.PLAY) {
            // Szenzor nélküli készüléken ujjal vezethető
            if (a == MotionEvent.ACTION_UP) {
                tiltX = tiltY = 0f;
            } else {
                float s = getWidth() / Game.W;
                tiltX = clamp((e.getX() / s - game.x) / 200f);
                tiltY = clamp((game.y - e.getY() / s) / 200f);
            }
            return true;
        }
        if (a == MotionEvent.ACTION_DOWN && stateAge > 0.6f) {
            listener.onCalibrate();
            if (game.state == Game.PLAY) {
                setState(Game.PAUSED);
            } else if (game.state == Game.PAUSED) {
                setState(Game.PLAY);
                game.safe = Math.max(game.safe, 1.2f);
            } else {
                game.start();
                newBest = false;
                stateAge = 0f;
            }
        }
        return true;
    }

    private static float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (w > 0) game.setHeight(h * Game.W / w);
        skyKey = -1;
    }

    /** Egy képkockányi idő léptetése. */
    void tick(float dt) {
        clock += dt;
        stateAge += dt;
        shake = Math.max(0f, shake - dt * 2.5f);
        game.update(dt, tiltX, tiltY);
        if (game.vx > 90f) faceTarget = 1f;
        if (game.vx < -90f) faceTarget = -1f;
        face += (faceTarget - face) * Math.min(1f, dt * 12f);
        int ev = game.takeEvents();
        if (ev != 0) {
            if ((ev & Game.EV_HIT) != 0) shake = 1f;
            if ((ev & Game.EV_OVER) != 0) {
                stateAge = 0f;
                if (game.score() > best) {
                    best = game.score();
                    newBest = true;
                }
                listener.onGameOver(best);
            }
            listener.onEvents(ev);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        if (last != 0) tick(Math.min(0.04f, (now - last) / 1e9f));
        last = now;
        render(c);
        postInvalidateOnAnimation();
    }

    void render(Canvas c) {
        float s = getWidth() / Game.W;
        float h = game.height;
        c.save();
        c.scale(s, s);
        drawBackground(c, h);

        c.save();
        c.translate((float) Math.sin(clock * 70f) * 16f * shake, (float) Math.cos(clock * 57f) * 12f * shake);
        for (int i = 0; i < game.items.size(); i++) {
            Game.Item it = game.items.get(i);
            if (it.type == Game.LEDGE) drawLedge(c, it);
        }
        for (int i = 0; i < game.items.size(); i++) {
            Game.Item it = game.items.get(i);
            if (it.type == Game.THORN) drawThorn(c, it);
            else if (it.type == Game.DROP) drawDrop(c, it.x, it.y + (float) Math.sin(clock * 3f + it.seed) * 8f, it.r);
            else if (it.type == Game.HEART) drawHeart(c, it.x, it.y, it.r * (1f + 0.1f * (float) Math.sin(clock * 6f)), 0xFFFF5468);
        }
        drawStone(c);
        c.restore();

        if (game.state != Game.READY) drawHud(c);
        if (game.state != Game.PLAY) drawPanel(c, h);
        c.restore();
    }

    private static int mix(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (a >>> sh) & 255, y = (b >>> sh) & 255;
            r |= Math.round(x + (y - x) * t) << sh;
        }
        return r;
    }

    private void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void drawBackground(Canvas c, float h) {
        float pos = game.distance / 9000f;
        int key = (int) (pos * 60f);
        if (key != skyKey) {
            skyKey = key;
            int i = (int) pos;
            float t = pos - i;
            int[] a = SKY[i % SKY.length], b = SKY[(i + 1) % SKY.length];
            int midSky = mix(mix(a[0], b[0], t), mix(a[1], b[1], t), 0.5f);
            leaf[0] = mix(midSky, 0xFF122B33, 0.3f);
            leaf[1] = mix(midSky, 0xFF101F2A, 0.55f);
            sky.setShader(new LinearGradient(0f, 0f, 0f, h, mix(a[0], b[0], t), mix(a[1], b[1], t), Shader.TileMode.CLAMP));
        }
        c.drawRect(0f, 0f, Game.W, h, sky);

        // Szentjánosbogarak
        for (int i = 0; i < 26; i++) {
            float span = h + 80f;
            float fy = ((i * 397f + game.distance * (0.12f + (i % 5) * 0.03f)) % span) - 40f;
            float fx = (i * 271f) % 1000f + (float) Math.sin(clock * 0.7f + i) * 26f;
            int al = (int) (90 + 80 * Math.sin(clock * 2f + i * 1.7f));
            fill((al << 24) | 0xFFF2A8);
            c.drawCircle(fx, fy, 4f + i % 3 * 2f, p);
        }
        // Lombok a két szélen, két mélységben
        for (int layer = 0; layer < 2; layer++) {
            float gap = 330f;
            float off = game.distance * (0.25f + layer * 0.25f);
            int first = (int) (off / gap);
            fill(leaf[layer]);
            for (int k = -1; k < h / gap + 2; k++) {
                float ly = off % gap + k * gap;
                int id = first - k + 1000;
                float size = 120f + (id * 53 % 60) - layer * 25f;
                float lx = id % 2 == 0 ? -20f : 1020f;
                float dir = id % 2 == 0 ? 1f : -1f;
                c.drawCircle(lx, ly, size, p);
                c.drawCircle(lx + dir * size * 0.75f, ly + size * 0.35f, size * 0.6f, p);
                c.drawCircle(lx + dir * size * 0.55f, ly - size * 0.6f, size * 0.55f, p);
            }
        }
    }

    private void drawLedge(Canvas c, Game.Item it) {
        ledgeHalf(c, it.x - it.gap / 2f, it.y, -1f, it.seed);
        ledgeHalf(c, it.x + it.gap / 2f, it.y, 1f, it.seed + 7);
    }

    /** dir: merre nyúlik a szikla a réstől kifelé */
    private void ledgeHalf(Canvas c, float edge, float y, float dir, int seed) {
        float t = y - Game.LEDGE_H / 2f, b = y + Game.LEDGE_H / 2f;
        float far = dir < 0 ? -40f : 1040f;
        path.reset();
        path.moveTo(far, t);
        path.lineTo(edge + dir * 34f, t);
        path.quadTo(edge - dir * 4f, t + 4f, edge, y - 6f);
        path.quadTo(edge + dir * 4f, b - 8f, edge + dir * 60f, b);
        path.lineTo(far, b + 26f);
        path.close();
        fill(0xFFA3B4CA);
        c.drawPath(path, p);
        line.setColor(INK);
        line.setStrokeWidth(7f);
        c.drawPath(path, line);
        // Fény, repedések, moha
        line.setColor(0x88FFFFFF);
        line.setStrokeWidth(6f);
        c.drawLine(far, t + 30f, edge + dir * 40f, t + 30f, line);
        line.setColor(0xAA4C5A70);
        line.setStrokeWidth(4f);
        for (float d = 90f + seed % 50; d < 800f; d += 170f) {
            float cx = edge + dir * d;
            c.drawLine(cx, t + 40f, cx + 18f, y + 12f, line);
            c.drawLine(cx + 18f, y + 12f, cx - 6f, b - 6f, line);
        }
        fill(0xFF6FA85A);
        for (float d = 46f; d < 900f; d += 44f) {
            float cx = edge + dir * d;
            c.drawCircle(cx, t + 2f, 20f + (int) (d + seed) % 9, p);
        }
    }

    private void drawThorn(Canvas c, Game.Item it) {
        c.save();
        c.translate(it.x, it.y);
        c.rotate(it.phase * 40f);
        path.reset();
        int n = 11;
        for (int i = 0; i < n * 2; i++) {
            double a = Math.PI * i / n;
            float r = i % 2 == 0 ? it.r * 1.32f : it.r * 0.82f;
            float px = (float) Math.cos(a) * r, py = (float) Math.sin(a) * r;
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        fill(0xFF8E3B6B);
        c.drawPath(path, p);
        line.setColor(INK);
        line.setStrokeWidth(7f);
        c.drawPath(path, line);
        fill(0xFFB9568A);
        c.drawCircle(0f, 0f, it.r * 0.62f, p);
        c.restore();
        fill(0x66FFFFFF);
        c.drawCircle(it.x - it.r * 0.22f, it.y - it.r * 0.26f, it.r * 0.16f, p);
    }

    private void drawDrop(Canvas c, float x, float y, float r) {
        fill(0x33FFD84A);
        c.drawCircle(x, y, r * 1.7f, p);
        path.reset();
        path.moveTo(x, y - r * 1.35f);
        path.cubicTo(x + r * 0.35f, y - r * 0.6f, x + r, y - r * 0.2f, x + r, y + r * 0.3f);
        path.cubicTo(x + r, y + r * 1.3f, x - r, y + r * 1.3f, x - r, y + r * 0.3f);
        path.cubicTo(x - r, y - r * 0.2f, x - r * 0.35f, y - r * 0.6f, x, y - r * 1.35f);
        path.close();
        fill(0xFFFFB81C);
        c.drawPath(path, p);
        line.setColor(INK);
        line.setStrokeWidth(5f);
        c.drawPath(path, line);
        fill(0xDDFFFFFF);
        c.drawCircle(x + r * 0.35f, y - r * 0.02f, r * 0.2f, p);
    }

    private void drawHeart(Canvas c, float x, float y, float r, int color) {
        path.reset();
        path.moveTo(x, y + r);
        path.cubicTo(x - r * 1.7f, y - r * 0.2f, x - r * 0.8f, y - r * 1.4f, x, y - r * 0.45f);
        path.cubicTo(x + r * 0.8f, y - r * 1.4f, x + r * 1.7f, y - r * 0.2f, x, y + r);
        path.close();
        fill(color);
        c.drawPath(path, p);
        line.setColor(INK);
        line.setStrokeWidth(5f);
        c.drawPath(path, line);
    }

    private int frame() {
        // 0-5: emelkedés, 6-11: lebegés pislogással
        if (game.state == Game.PLAY && stateAge < 0.72f && game.time < 1f) return (int) (stateAge / 0.12f);
        float t = clock % 3.4f;
        if (t < 0.07f || (t > 0.2f && t < 0.27f)) return 8;
        if (t < 0.2f) return 9;
        return 6;
    }

    private void drawStone(Canvas c) {
        boolean over = game.state == Game.OVER;
        if (game.safe > 0f && game.time > 1.5f && !over && game.state == Game.PLAY
                && (int) (clock * 12f) % 2 == 0) return;
        float bob = (float) Math.sin(clock * 2.6f) * 9f;
        float fall = over ? stateAge * stateAge * 1600f : 0f;
        float x = game.x, y = game.y + bob + fall;
        if (y > game.height + 300f) return;
        // Lebegés fénye a kő alatt
        if (!over) {
            for (int i = 0; i < 3; i++) {
                float t = (clock * 0.9f + i / 3f) % 1f;
                fill(((int) (110 * (1f - t)) << 24) | 0xFFE58A);
                float rw = 80f * (1f - t * 0.55f);
                dst.set(x - rw, y + 88f + t * 80f, x + rw, y + 88f + t * 80f + 20f * (1f - t * 0.5f));
                c.drawOval(dst, p);
            }
        }
        int f = over ? 9 : frame();
        src.set(f % COLS * FRAME, f / COLS * FRAME, (f % COLS + 1) * FRAME, (f / COLS + 1) * FRAME);
        c.save();
        c.translate(x, y);
        c.rotate(over ? stateAge * 160f : clamp(game.vx / 900f) * 16f);
        float fx = Math.abs(face) < 0.15f ? 0.15f : face;
        c.scale(fx, 1f);
        dst.set(-105f, -105f, 105f, 105f);
        c.drawBitmap(sheet, src, dst, sprite);
        c.restore();
    }

    private void text(Canvas c, String t, float x, float y, float size, int color, Paint.Align align) {
        p.setTextAlign(align);
        p.setTextSize(size);
        fill(0x99000000);
        c.drawText(t, x + 3f, y + 4f, p);
        fill(color);
        c.drawText(t, x, y, p);
    }

    private void drawHud(Canvas c) {
        float y = 150f;
        for (int i = 0; i < Game.MAX_LIVES; i++) {
            drawHeart(c, 70f + i * 76f, y - 20f, 28f, i < game.lives ? 0xFFFF5468 : 0x66202838);
        }
        text(c, String.valueOf(game.score()), 500f, y + 8f, 92f, 0xFFFFFFFF, Paint.Align.CENTER);
        text(c, game.metres() + " m", 500f, y + 58f, 38f, 0xFFE4ECF5, Paint.Align.CENTER);
        text(c, String.valueOf(game.drops), 945f, y, 56f, 0xFFFFD84A, Paint.Align.RIGHT);
        drawDrop(c, 945f - String.valueOf(game.drops).length() * 34f - 45f, y - 18f, 22f);
    }

    private void drawPanel(Canvas c, float h) {
        boolean ready = game.state == Game.READY, over = game.state == Game.OVER;
        if (!ready) {
            fill(0x88101828);
            c.drawRect(0f, 0f, Game.W, h, p);
        }
        float y = h * 0.24f;
        Paint.Align mid = Paint.Align.CENTER;
        if (ready) {
            text(c, "Lebegő Kő", 500f, y, 150f, 0xFFFFD84A, mid);
            text(c, "Döntsd a telefont, és vezesd át", 500f, y + 105f, 48f, 0xFFFFFFFF, mid);
            text(c, "a követ a sziklák között!", 500f, y + 168f, 48f, 0xFFFFFFFF, mid);
            if (!tiltOk) text(c, "Nincs dőlésérzékelő: húzd az ujjadat!", 500f, y + 250f, 42f, 0xFFFFB0A0, mid);
            if (best > 0) text(c, "Rekord: " + best, 500f, h * 0.77f, 54f, 0xFFFFD84A, mid);
        } else if (over) {
            text(c, newBest ? "Új rekord!" : "Lepottyant!", 500f, y, 130f, 0xFFFFD84A, mid);
            text(c, String.valueOf(game.score()), 500f, y + 230f, 210f, 0xFFFFFFFF, mid);
            text(c, game.metres() + " méter  +  " + game.drops + " aranycsepp", 500f, y + 320f, 48f, 0xFFFFFFFF, mid);
            text(c, "Rekord: " + best, 500f, y + 400f, 54f, 0xFFFFD84A, mid);
        } else {
            text(c, "Szünet", 500f, y, 130f, 0xFFFFFFFF, mid);
        }
        if (over && stateAge < 0.6f) return;
        float pulse = 1f + 0.03f * (float) Math.sin(clock * 5f);
        String cta = ready ? "Koppints az induláshoz" : over ? "Koppints az újrához" : "Koppints a folytatáshoz";
        text(c, cta, 500f, h * 0.85f, 62f * pulse, 0xFFFFFFFF, mid);
        text(c, "Tartsd kényelmesen: ez lesz az alaphelyzet", 500f, h * 0.85f + 66f, 38f, 0xFFE4ECF5, mid);
    }
}
