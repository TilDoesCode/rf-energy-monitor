package dev.gridwatch.client.view;

import dev.gridwatch.client.Canvas;

/** Draws onto another canvas with an offset and uniform scale (map zoom/pan, previews). */
public final class TransformCanvas extends Canvas {
    private final Canvas inner;
    private final float ox, oy, k;

    public TransformCanvas(Canvas inner, float ox, float oy, float k) {
        super(inner.font());
        this.inner = inner;
        this.ox = ox;
        this.oy = oy;
        this.k = k;
    }

    public float scale() {
        return k;
    }

    public float toScreenX(float x) {
        return ox + x * k;
    }

    public float toScreenY(float y) {
        return oy + y * k;
    }

    @Override
    public void quad(float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4, int argb, int layer) {
        inner.quad(ox + x1 * k, oy + y1 * k, ox + x2 * k, oy + y2 * k, ox + x3 * k, oy + y3 * k, ox + x4 * k, oy + y4 * k, argb, layer);
    }

    @Override
    public void text(String s, float x, float y, int argb, float scale) {
        inner.text(s, ox + x * k, oy + y * k, argb, scale * k);
    }
}
