package com.extantape.lanterngraves.marker;

import com.extantape.lanterngraves.Settings;
import com.extantape.lanterngraves.grave.Grave;
import com.extantape.lanterngraves.grave.GraveService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The lantern over each grave. It's made of entities that are never saved with the world: a lantern
 * everyone sees on a dark post, a glowing copy only the owner and their friends see (it shows through
 * walls), the owner's name, and an invisible box to right-click. Whenever the grave's chunk is loaded
 * and any of them is missing or has been moved, they're put back. Nothing about a grave is stored in
 * them, and no world block is changed for them, so there's nothing for anyone to break or carry off.
 *
 * <p>A few faint sparkles drift around the lantern, sent only to players already close enough to see
 * it. They carry no name or owner, so they tell nobody more than the lantern does (D231).
 */
public final class Markers {
    private static final float LANTERN_SCALE = 1.0f;
    /** The post: a dark oak fence post with nothing to join, which reads as a thin wooden pole. */
    private static final Material POST = Material.DARK_OAK_FENCE;
    /** Scoreboard tags on the parts, so commands and tests can tell them apart. Never sent to players. */
    public static final String TAG_POST = "lanterngraves_post", TAG_LANTERN = "lanterngraves_lantern";
    /** Sparkles reach players within this many blocks, well inside the lantern's own view range. */
    static final double SPARKLE_RANGE = 24;

    private final Plugin plugin;
    private final GraveService graves;
    private final NamespacedKey key;
    private Settings settings;
    private final Map<UUID, Parts> live = new HashMap<>();

    /** {@code label} carries the owner's name and {@code anon} just "Grave"; each player sees one of them (D231). */
    private record Parts(Layout layout, BlockDisplay lantern, BlockDisplay glow, BlockDisplay post,
                         TextDisplay label, TextDisplay anon, Interaction hitbox) {
        List<Entity> all() {
            List<Entity> l = new java.util.ArrayList<>(List.of(lantern, glow, hitbox));
            if (post != null) l.add(post);
            if (label != null) { l.add(label); l.add(anon); }
            return l;
        }
    }

    private final GraveNames names;

    public Markers(Plugin plugin, GraveService graves, Settings settings, GraveNames names) {
        this.plugin = plugin;
        this.names = names;
        this.graves = graves;
        this.settings = settings;
        this.key = new NamespacedKey(plugin, "grave");
    }

    public void settings(Settings settings) {
        this.settings = settings;
        for (Grave g : graves.all()) remove(g, false);
    }

    public Plugin plugin() {
        return plugin;
    }

    /** Whether an entity is one of the live parts of a lantern we're keeping. */
    public boolean tracked(Entity e) {
        for (Parts p : live.values()) if (p.all().contains(e)) return true;
        return false;
    }

    /** The grave an entity marks, or null if it isn't one of ours. */
    public UUID graveOf(Entity e) {
        String s = e.getPersistentDataContainer().get(key, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public boolean ours(Entity e) {
        return e.getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    public void spawn(Grave g) {
        if (!g.settled()) return;
        World w = Bukkit.getWorld(g.world());
        if (w == null || !w.isChunkLoaded(g.blockX() >> 4, g.blockZ() >> 4)) return;
        Parts p = live.get(g.id());
        Location base = base(g, w);
        Layout layout = layout(base, w);
        if (p == null || !p.layout.equals(layout) || p.all().stream().anyMatch(e -> !e.isValid())) {
            // Missing, killed, or the room around it changed (someone built over it): build it again.
            if (p != null) p.all().forEach(Entity::remove);
            live.put(g.id(), create(g, w, base, layout));
        } else {
            for (Entity e : p.all()) {
                Location want = e == p.label || e == p.anon ? base.clone().add(0, layout.label(), 0) : base;
                if (e.getLocation().distanceSquared(want) > 0.0001) e.teleport(want);
            }
        }
        light(g, w);
    }

    /**
     * Where the lantern shows: the grave's own block, or if something solid now fills it (sand fell,
     * someone built there), the first open block above, so it can still be seen and clicked.
     */
    public Location base(Grave g, World w) {
        int y = g.blockY();
        if (!w.isChunkLoaded(g.blockX() >> 4, g.blockZ() >> 4)) return new Location(w, g.x(), g.y(), g.z());
        for (int i = 0; i < 8 && y < w.getMaxHeight() - 1 && w.getBlockAt(g.blockX(), y, g.blockZ()).getType().isOccluding(); i++) y++;
        return new Location(w, g.x(), g.y() + (y - g.blockY()), g.z());
    }

    /** On a post if the post is on and the blocks the raised lantern would fill are open; low otherwise. */
    Layout layout(Location base, World w) {
        if (!settings.post()) return Layout.choose(false, false);
        int x = base.getBlockX(), z = base.getBlockZ();
        int from = (int) Math.floor(base.getY() + Layout.LOW_LIFT), to = (int) Math.floor(base.getY() + Layout.reach());
        boolean room = true;
        for (int y = Math.max(from, base.getBlockY() + 1); y <= to && room; y++) {
            room = y < w.getMaxHeight() && w.getBlockAt(x, y, z).isPassable();
        }
        return Layout.choose(true, room);
    }

    private Parts create(Grave g, World w, Location at, Layout layout) {
        Lantern data = (Lantern) Material.LANTERN.createBlockData();
        data.setHanging(false);
        Transformation t = new Transformation(new Vector3f(-LANTERN_SCALE / 2, layout.lift(), -LANTERN_SCALE / 2),
                new AxisAngle4f(), new Vector3f(LANTERN_SCALE), new AxisAngle4f());
        BlockDisplay lantern = w.spawn(at, BlockDisplay.class, d -> {
            d.setBlock(data);
            d.setTransformation(t);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(2.0f);
            tag(d, g);
            d.addScoreboardTag(TAG_LANTERN);
        });
        // The post stands from the ground to the lantern's base. It's lit by the world (and the light block),
        // so it's dark against snow by day and softly lit by the lantern at night. Not in a crawl space.
        BlockDisplay post = !layout.hasPost() ? null : w.spawn(at, BlockDisplay.class, d -> {
            d.setBlock(POST.createBlockData());
            d.setTransformation(new Transformation(new Vector3f(-0.5f, 0f, -0.5f), new AxisAngle4f(),
                    new Vector3f(1f, layout.post(), 1f), new AxisAngle4f()));
            d.setViewRange(2.0f);
            tag(d, g);
            d.addScoreboardTag(TAG_POST);
        });
        BlockDisplay glow = w.spawn(at, BlockDisplay.class, d -> {
            d.setBlock(data);
            d.setTransformation(t);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setGlowing(true);
            d.setGlowColorOverride(Color.fromRGB(0xFFC94A));
            d.setViewRange(4.0f);
            d.setVisibleByDefault(false);
            tag(d, g);
        });
        TextDisplay label = !settings.label() ? null : w.spawn(at.clone().add(0, layout.label(), 0), TextDisplay.class, d -> {
            d.text(Component.text(g.ownerName() + "'s grave", NamedTextColor.GOLD)
                    .appendNewline().append(Component.text("Right-click to collect", NamedTextColor.GRAY)));
            d.setBillboard(Display.Billboard.CENTER);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(0.5f);
            d.setShadowed(true);
            d.setVisibleByDefault(false);
            tag(d, g);
        });
        TextDisplay anon = label == null ? null : w.spawn(at.clone().add(0, layout.label(), 0), TextDisplay.class, d -> {
            d.text(Component.text("Grave", NamedTextColor.GOLD));
            d.setBillboard(Display.Billboard.CENTER);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(0.5f);
            d.setShadowed(true);
            d.setVisibleByDefault(false);
            tag(d, g);
        });
        Interaction hitbox = w.spawn(at, Interaction.class, i -> {
            i.setInteractionWidth(0.8f);
            i.setInteractionHeight(layout.hitbox());
            i.setResponsive(true);
            tag(i, g);
        });
        Parts parts = new Parts(layout, lantern, glow, post, label, anon, hitbox);
        showGlowTo(g, parts);
        return parts;
    }

    private void tag(Entity e, Grave g) {
        e.setPersistent(false);
        e.setSilent(true);
        e.setInvulnerable(true);
        e.getPersistentDataContainer().set(key, PersistentDataType.STRING, g.id().toString());
    }

    private void showGlowTo(Grave g, Parts parts) {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (g.mayOpen(p.getUniqueId(), now)) p.showEntity(plugin, parts.glow);
            else p.hideEntity(plugin, parts.glow);
            if (parts.label == null) continue;
            // The owner's name only for players the server's groups allow; "Grave" for everyone else (D231).
            boolean named = names.showName(p, g);
            if (named) { p.showEntity(plugin, parts.label); p.hideEntity(plugin, parts.anon); }
            else { p.hideEntity(plugin, parts.label); p.showEntity(plugin, parts.anon); }
        }
    }

    /** After a grant changes, or a player joins: who sees the glowing copy. */
    public void refreshViewers(Grave g) {
        Parts p = live.get(g.id());
        if (p != null && p.glow.isValid()) showGlowTo(g, p);
    }

    public void refreshViewers() {
        for (Grave g : graves.all()) refreshViewers(g);
    }

    private void light(Grave g, World w) {
        Block b = w.getBlockAt(g.blockX(), g.blockY(), g.blockZ());
        if (g.lightPlaced() && b.getType() != Material.LIGHT) {
            g.lightPlaced(false); // something else took the spot; it's theirs now
            graves.persist(g);
        }
        if (settings.light() && !g.lightPlaced() && (b.getType() == Material.AIR || b.getType() == Material.CAVE_AIR)) {
            Light light = (Light) Material.LIGHT.createBlockData();
            light.setLevel(settings.lightLevel());
            b.setBlockData(light, false);
            g.lightPlaced(true);
            graves.persist(g);
        } else if (!settings.light() && g.lightPlaced() && b.getType() == Material.LIGHT) {
            b.setType(Material.AIR, false);
            g.lightPlaced(false);
            graves.persist(g);
        }
    }

    /** Takes the lantern down for good: the grave is empty or has moved. */
    public void remove(Grave g) {
        remove(g, true);
    }

    private void remove(Grave g, boolean lightToo) {
        Parts p = live.remove(g.id());
        if (p != null) p.all().forEach(Entity::remove);
        if (!lightToo || !g.lightPlaced()) return;
        World w = Bukkit.getWorld(g.world());
        if (w == null) return;
        Block b = w.getBlockAt(g.blockX(), g.blockY(), g.blockZ());
        if (b.getType() == Material.LIGHT) b.setType(Material.AIR, false);
        g.lightPlaced(false);
    }

    /** Every second: put back anything missing or moved, for graves in loaded chunks. */
    public void tick() {
        for (Grave g : graves.all()) spawn(g);
        refreshViewers(); // grants can run out
        if (settings.sparkle()) sparkle();
        live.keySet().removeIf(id -> {
            if (graves.get(id) != null) return false;
            live.get(id).all().forEach(Entity::remove);
            return true;
        });
    }

    /**
     * One faint glow sparkle near each lantern, once a second, for players within {@link #SPARKLE_RANGE}. Glow
     * sparkles are drawn at full brightness, so they show at night, and their pale teal shows against snow. With
     * nobody near a grave this costs one distance check per player in that world.
     */
    private void sparkle() {
        Map<World, List<Player>> players = new HashMap<>();
        double range2 = SPARKLE_RANGE * SPARKLE_RANGE;
        for (Parts p : live.values()) {
            if (!p.lantern.isValid()) continue;
            Location at = p.lantern.getLocation().add(0, p.layout.lift() + 0.3, 0);
            List<Player> near = new java.util.ArrayList<>();
            for (Player pl : players.computeIfAbsent(at.getWorld(), World::getPlayers)) {
                if (pl.getLocation().distanceSquared(at) <= range2) near.add(pl);
            }
            if (near.isEmpty()) continue;
            new com.destroystokyo.paper.ParticleBuilder(org.bukkit.Particle.GLOW)
                    .location(at).count(1).offset(0.3, 0.35, 0.3).extra(0).receivers(near).spawn();
        }
    }

    /** On shutdown. The entities would vanish anyway; this just doesn't leave them for a plugin reload. */
    public void removeAll() {
        for (Parts p : live.values()) p.all().forEach(Entity::remove);
        live.clear();
    }
}
