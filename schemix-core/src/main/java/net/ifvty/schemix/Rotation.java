package net.ifvty.schemix;

/** A clockwise rotation around the vertical (Y) axis, in 90 degree steps, as seen from above. */
public enum Rotation {
    NONE(0), CLOCKWISE_90(90), CLOCKWISE_180(180), COUNTERCLOCKWISE_90(270);

    private final int degrees;

    Rotation(int degrees) { this.degrees = degrees; }

    /** @return clockwise degrees, one of 0, 90, 180, 270 */
    public int degrees() { return degrees; }

    /** @return the rotation equivalent to applying {@code this} and then {@code other} */
    public Rotation plus(Rotation other) { return ofDegrees(degrees + other.degrees); }

    public Rotation inverse() { return ofDegrees(-degrees); }

    /**
     * @param degrees any multiple of 90 (negative values rotate counter-clockwise)
     * @throws IllegalArgumentException if not a multiple of 90
     */
    public static Rotation ofDegrees(int degrees) {
        if (degrees % 90 != 0) {
            throw new IllegalArgumentException("Only multiples of 90 degrees are supported, got " + degrees);
        }
        switch (((degrees % 360) + 360) % 360) {
            case 0: return NONE;
            case 90: return CLOCKWISE_90;
            case 180: return CLOCKWISE_180;
            default: return COUNTERCLOCKWISE_90;
        }
    }
}
