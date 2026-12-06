package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.Config;

/** A local category pulse; settings are captured on click so an in-progress animation stays consistent. */
final class CategoryFlash {
    static final long PERIOD = 220_000_000L;
    private String category;
    private long started;
    private long period = PERIOD;
    private int count = 2;
    private int targetColor = 0xFF0000;

    void start(String category, long now) {
        this.category = category;
        started = now;
        period = Config.PERIODIC_TABLE_FLASH_MILLIS.get() * 1_000_000L;
        count = Config.PERIODIC_TABLE_FLASH_COUNT.get();
        targetColor = Config.PERIODIC_TABLE_FLASH_COLOR.get();
    }

    /** A fixed peak keeps cached artwork independent of animation timing and later setting changes. */
    static CategoryFlash peak(String category, int color) {
        CategoryFlash flash = new CategoryFlash();
        flash.category = category;
        flash.count = 1;
        flash.targetColor = color;
        return flash;
    }

    String category() {
        return category;
    }

    int targetColor() {
        return targetColor;
    }

    float amount(long now) {
        if (!active(now))
            return 0;
        double phase = ((now - started) % period) / (double) period;
        return (float) Math.pow(Math.sin(Math.PI * phase), 2);
    }

    boolean active(long now) {
        return category != null && now >= started && now - started < period * count;
    }

    /** Preserves the theme ink's alpha while tinting matching symbols. */
    int color(String category, int ink, long now) {
        if (this.category == null || !this.category.equals(category))
            return ink;
        float amount = amount(now);
        int red = Math.round((ink >>> 16 & 255) * (1 - amount) + (targetColor >>> 16 & 255) * amount);
        int green = Math.round((ink >>> 8 & 255) * (1 - amount) + (targetColor >>> 8 & 255) * amount);
        int blue = Math.round((ink & 255) * (1 - amount) + (targetColor & 255) * amount);
        return ink & 0xff000000 | red << 16 | green << 8 | blue;
    }
}
