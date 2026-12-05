package dev.gridwatch.logic;

public final class RingBuffer {
    private final float[] data;
    private int head;
    private int size;

    public RingBuffer(int capacity) {
        this.data = new float[capacity];
    }

    public void push(float v) {
        data[head] = v;
        head = (head + 1) % data.length;
        if (size < data.length) size++;
    }

    public int size() {
        return size;
    }

    public int capacity() {
        return data.length;
    }

    /** Oldest first. */
    public float[] toArray() {
        float[] out = new float[size];
        int start = (head - size + data.length) % data.length;
        for (int i = 0; i < size; i++) out[i] = data[(start + i) % data.length];
        return out;
    }

    public float latest() {
        return size == 0 ? 0f : data[(head - 1 + data.length) % data.length];
    }
}
