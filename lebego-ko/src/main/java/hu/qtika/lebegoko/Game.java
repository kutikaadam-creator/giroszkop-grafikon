package hu.qtika.lebegoko;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A játék szabályai, Android-függőség nélkül. A pálya mindig 1000 egység széles. */
public class Game {

    public static final float W = 1000f;
    public static final float R = 70f;
    public static final int READY = 0, PLAY = 1, PAUSED = 2, OVER = 3;
    public static final int LEDGE = 0, THORN = 1, DROP = 2, HEART = 3;
    public static final int EV_DROP = 1, EV_HIT = 2, EV_OVER = 4, EV_HEART = 8;
    public static final float LEDGE_H = 96f;
    public static final int MAX_LIVES = 3;

    public static class Item {
        public int type;
        public float x, y, baseX, amp, phase, freq;
        public float gap;
        public float r;
        public int seed;
    }

    public final List<Item> items = new ArrayList<Item>();
    public int state = READY;
    public float height = 2000f;
    public float x, y, vx, vy;
    public float time, distance, safe;
    public int lives, drops;
    private float nextRow, lastGapX, sinceHeart;
    private int rows;
    private int events;
    private final Random rnd;

    public Game(long seed) {
        rnd = new Random(seed);
        reset();
    }

    public void setHeight(float h) {
        height = h;
        if (state == READY) y = h * 0.62f;
    }

    private void reset() {
        items.clear();
        x = W / 2f;
        y = height * 0.62f;
        vx = vy = time = distance = sinceHeart = 0f;
        safe = 1.5f;
        lives = MAX_LIVES;
        drops = 0;
        rows = 0;
        nextRow = 250f;
        lastGapX = W / 2f;
    }

    public void start() {
        reset();
        state = PLAY;
    }

    public int metres() {
        return (int) (distance / 100f);
    }

    public int score() {
        return metres() + drops * 5;
    }

    public float speed() {
        return Math.min(620f, 270f + time * 3.6f);
    }

    public int takeEvents() {
        int e = events;
        events = 0;
        return e;
    }

    /** tx: jobbra +1, ty: felfelé +1 */
    public void update(float dt, float tx, float ty) {
        if (state != PLAY) return;
        time += dt;
        sinceHeart += dt;
        if (safe > 0f) safe -= dt;

        float k = 1f - (float) Math.exp(-5.5f * dt);
        vx += (tx * 900f - vx) * k;
        vy += (-ty * 800f - vy) * k;
        x += vx * dt;
        y += vy * dt;
        if (x < R) { x = R; vx = Math.abs(vx) * 0.35f; }
        if (x > W - R) { x = W - R; vx = -Math.abs(vx) * 0.35f; }
        float top = height * 0.2f, bottom = height - 130f;
        if (y < top) { y = top; vy = 0f; }
        if (y > bottom) { y = bottom; vy = 0f; }

        float step = speed() * dt;
        distance += step;
        nextRow -= step;
        if (nextRow <= 0f) spawnRow();

        for (int i = items.size() - 1; i >= 0; i--) {
            Item it = items.get(i);
            it.y += step;
            it.phase += it.freq * dt;
            it.x = it.baseX + (float) Math.sin(it.phase) * it.amp;
            if (it.y > height + 200f) {
                items.remove(i);
            } else if (it.type == DROP || it.type == HEART) {
                if (near(it.x, it.y, it.r + R + 18f)) {
                    items.remove(i);
                    if (it.type == DROP) {
                        drops++;
                        events |= EV_DROP;
                    } else {
                        lives = Math.min(MAX_LIVES, lives + 1);
                        events |= EV_HEART;
                    }
                }
            } else if (safe <= 0f && hits(it)) {
                lives--;
                safe = 1.8f;
                events |= EV_HIT;
                if (lives <= 0) {
                    state = OVER;
                    events |= EV_OVER;
                    return;
                }
            }
        }
    }

    private boolean near(float ox, float oy, float dist) {
        float dx = ox - x, dy = oy - y;
        return dx * dx + dy * dy < dist * dist;
    }

    private boolean hits(Item it) {
        if (it.type == THORN) return near(it.x, it.y, it.r + R);
        float dy = Math.max(0f, Math.abs(y - it.y) - LEDGE_H / 2f);
        if (dy >= R) return false;
        float reach = (float) Math.sqrt(R * R - dy * dy);
        return x - reach < it.x - it.gap / 2f || x + reach > it.x + it.gap / 2f;
    }

    private Item add(int type, float px, float py, float r) {
        Item it = new Item();
        it.type = type;
        it.x = it.baseX = px;
        it.y = py;
        it.r = r;
        it.seed = rnd.nextInt(1000);
        items.add(it);
        return it;
    }

    private void spawnRow() {
        rows++;
        float hard = Math.min(1f, time / 90f);
        float y0 = -140f;
        float spacing = 640f + 60f * hard;
        if (rows > 3 && rnd.nextFloat() < 0.32f) {
            // Sodródó tüskegolyók
            int n = rnd.nextFloat() < hard * 0.7f ? 2 : 1;
            for (int i = 0; i < n; i++) {
                Item t = add(THORN, 0f, y0 - i * 330f, 58f);
                t.baseX = 300f + rnd.nextFloat() * 400f;
                t.amp = 130f + rnd.nextFloat() * 110f;
                t.freq = 0.9f + hard * 0.8f;
                t.phase = rnd.nextFloat() * 6.28f;
                t.x = t.baseX + (float) Math.sin(t.phase) * t.amp;
            }
            lastGapX = W / 2f;
            if (n == 2) spacing += 330f;
            add(DROP, 150f + rnd.nextFloat() * 700f, y0 - 170f, 34f);
        } else {
            float gap = 470f - 150f * hard;
            float margin = gap / 2f + 60f;
            float shift = (rnd.nextFloat() * 2f - 1f) * (300f + 120f * hard);
            float gx = Math.max(margin, Math.min(W - margin, lastGapX + shift));
            Item l = add(LEDGE, gx, y0, 0f);
            l.gap = gap;
            if (rows > 8 && rnd.nextFloat() < 0.3f) {
                l.amp = Math.min(90f, Math.min(gx - gap / 2f, W - gx - gap / 2f));
                l.freq = 1.3f;
                l.phase = rnd.nextFloat() * 6.28f;
            }
            add(DROP, gx, y0, 34f);
            if (rnd.nextFloat() < 0.6f) {
                add(DROP, Math.max(90f, Math.min(910f, gx + (rnd.nextFloat() - 0.5f) * 500f)), y0 - 300f, 34f);
            }
            lastGapX = gx;
        }
        if (lives < MAX_LIVES && sinceHeart > 25f) {
            sinceHeart = 0f;
            add(HEART, 200f + rnd.nextFloat() * 600f, y0 - 420f, 40f);
        }
        nextRow += spacing;
    }
}
