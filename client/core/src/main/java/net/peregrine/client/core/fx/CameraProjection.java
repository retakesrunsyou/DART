package net.peregrine.client.core.fx;

/** Render-thread view shared by HUD markers and the world effect pass. Forward is camera -Z. */
public final class CameraProjection {
    private float qx, qy, qz, qw;
    private float rx, ry, rz, ux, uy, uz, fx, fy, fz;
    private float angle, aspect, stretch, scaleX, scaleY;
    private float slopeX, slopeY, marginX, marginY;
    private boolean valid;

    public void update(float x, float y, float z, float w, float degrees, float aspect, float stretch) {
        if (!valid || qx != x || qy != y || qz != z || qw != w) {
            float n = x * x + y * y + z * z + w * w;
            if (!(n > 0) || !Float.isFinite(n)) {
                valid = false;
                return;
            }
            qx = x;
            qy = y;
            qz = z;
            qw = w;
            float k = 2 / n;
            rx = 1 - k * (y * y + z * z);
            ry = k * (x * y + z * w);
            rz = k * (x * z - y * w);
            ux = k * (x * y - z * w);
            uy = 1 - k * (x * x + z * z);
            uz = k * (y * z + x * w);
            fx = -k * (x * z + y * w);
            fy = -k * (y * z - x * w);
            fz = k * (x * x + y * y) - 1;
        }
        if (valid && angle == degrees && this.aspect == aspect && this.stretch == stretch) return;
        valid = degrees > 0 && degrees < 180 && aspect > 0 && stretch > 0
                && Float.isFinite(aspect) && Float.isFinite(stretch);
        if (!valid) return;
        angle = degrees;
        this.aspect = aspect;
        this.stretch = stretch;
        float tan = (float) Math.tan(Math.toRadians(degrees) * 0.5);
        scaleY = 1 / tan;
        scaleX = scaleY * stretch / aspect;
        // Pad the four planes for camera bob, hurt tilt and near-edge motion.
        slopeX = tan * aspect / Math.min(stretch, 1f) * 1.2f + 0.18f;
        slopeY = tan * 1.2f + 0.18f;
        marginX = (float) Math.sqrt(1 + slopeX * slopeX);
        marginY = (float) Math.sqrt(1 + slopeY * slopeY);
    }

    public float[] project(float x, float y, float z, int width, int height) {
        float depth = fx * x + fy * y + fz * z;
        if (!valid || !(depth >= 0.05f) || width <= 0 || height <= 0) return null;
        float nx = (rx * x + ry * y + rz * z) * scaleX / depth;
        float ny = (ux * x + uy * y + uz * z) * scaleY / depth;
        return new float[] {(1 + nx) * (0.5f * width), (1 - ny) * (0.5f * height),
                (float) Math.sqrt(x * x + y * y + z * z)};
    }

    /** Camera-relative sphere test. Invalid or missing cameras must never hide geometry. */
    public boolean visible(float x, float y, float z, float radius) {
        if (!valid) return true;
        float depth = fx * x + fy * y + fz * z;
        float pad = radius + 0.35f;
        if (depth < -pad) return false;
        return Math.abs(rx * x + ry * y + rz * z) <= slopeX * depth + marginX * pad
                && Math.abs(ux * x + uy * y + uz * z) <= slopeY * depth + marginY * pad;
    }
}
