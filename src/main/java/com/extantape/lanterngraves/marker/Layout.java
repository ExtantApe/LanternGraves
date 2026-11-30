package com.extantape.lanterngraves.marker;

/**
 * How a grave's marker stands, measured up from the grave's spot: where the lantern floats, how tall the post under
 * it is, how tall the box you click is, and where the label goes. Kept apart from the entities so it can be tested
 * without a server.
 *
 * <p>With the post on and room above, the lantern sits on a post at about chest height. In a one-block-high gap
 * (a crawl space, a tunnel someone swam through) there's no room for it, so the lantern sits low as it did before
 * the post, with no post. With the post turned off it's exactly the 0.3 lantern.
 */
public record Layout(float lift, float post, float hitbox, double label) {
    /** The lantern block model is 9 pixels tall. */
    static final float LANTERN_HEIGHT = 9f / 16f;
    /** Where the lantern floats without a post: just off the ground, as in 0.3. */
    static final float LOW_LIFT = 0.15f;
    /** Where it sits on top of the post. */
    static final float POST_LIFT = 0.7f;
    /** The post reaches a little into the lantern's base, so no gap shows between them. */
    static final float POST_OVERLAP = 1f / 16f;

    static final Layout LOW = of(LOW_LIFT, 0f);
    static final Layout ON_POST = of(POST_LIFT, POST_LIFT + POST_OVERLAP);

    private static Layout of(float lift, float post) {
        // The click box covers the post and the lantern; the label floats just above, as in 0.3 (lift + 1.0).
        return new Layout(lift, post, lift + 0.95f, lift + 1.0);
    }

    /** {@code roomAbove}: whether the blocks the raised lantern would fill are open (see {@link #reach}). */
    public static Layout choose(boolean postOn, boolean roomAbove) {
        return postOn && roomAbove ? ON_POST : LOW;
    }

    /** How far above the grave's spot the raised lantern reaches, so the caller knows which blocks must be open. */
    public static double reach() {
        return POST_LIFT + LANTERN_HEIGHT;
    }

    public boolean hasPost() {
        return post > 0f;
    }
}
