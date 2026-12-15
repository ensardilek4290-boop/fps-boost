package com.fpsboost;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.CloudRenderMode;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.GraphicsMode;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.option.ParticlesMode;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public class FpsBoostClient implements ClientModInitializer {
    private static final int[] TARGETS = {60, 100, 144};
    private static final int MIN_VIEW = 4;
    private static final long WINDOW_NS = 1_000_000_000L;
    private static final int COOLDOWN_WINDOWS = 3;

    private KeyBinding toggleKey;
    private KeyBinding targetKey;

    private boolean enabled = true;
    private int targetIndex = 1;
    private int level = 0;
    private int cooldown = 0;
    private int frames = 0;
    private long windowStart = 0;
    private boolean baselineApplied = false;

    private int origView, origSim, origBlend;
    private double origEntity;
    private boolean origShadows;
    private ParticlesMode origParticles;
    private CloudRenderMode origClouds;
    private GraphicsMode origGraphics;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.fpsboost.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.fpsboost"));
        targetKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.fpsboost.target", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_L, "category.fpsboost"));

        WorldRenderEvents.END.register(ctx -> frames++);
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(this::restore);
    }

    private void onTick(MinecraftClient client) {
        while (toggleKey.wasPressed()) {
            enabled = !enabled;
            if (!enabled) restore(client);
            msg(client, "FPS Boost: " + (enabled ? "AÇIK" : "KAPALI"));
        }
        while (targetKey.wasPressed()) {
            targetIndex = (targetIndex + 1) % TARGETS.length;
            msg(client, "FPS hedefi: " + TARGETS[targetIndex]);
        }

        if (!enabled || client.world == null || client.player == null) {
            windowStart = 0;
            frames = 0;
            return;
        }

        GameOptions o = client.options;
        if (!baselineApplied) {
            saveOriginals(o);
            level = 0;
            applyLevel(o, 0);
            baselineApplied = true;
        }

        long now = System.nanoTime();
        if (windowStart == 0) {
            windowStart = now;
            frames = 0;
            return;
        }
        long elapsed = now - windowStart;
        if (elapsed < WINDOW_NS) return;

        double fps = frames * 1e9 / elapsed;
        frames = 0;
        windowStart = now;

        if (cooldown > 0) {
            cooldown--;
            return;
        }

        int target = TARGETS[targetIndex];
        if (fps < target * 0.9 && level < maxLevel()) {
            level++;
            applyLevel(o, level);
            cooldown = COOLDOWN_WINDOWS;
        } else if (fps > target * 1.35 && level > 0) {
            level--;
            applyLevel(o, level);
            cooldown = COOLDOWN_WINDOWS;
        }
    }

    private int maxLevel() {
        return 3 + Math.max(0, (origView - MIN_VIEW + 1) / 2);
    }

    private void saveOriginals(GameOptions o) {
        origView = o.getViewDistance().getValue();
        origSim = o.getSimulationDistance().getValue();
        origBlend = o.getBiomeBlendRadius().getValue();
        origEntity = o.getEntityDistanceScaling().getValue();
        origShadows = o.getEntityShadows().getValue();
        origParticles = o.getParticles().getValue();
        origClouds = o.getCloudRenderMode().getValue();
        origGraphics = o.getGraphicsMode().getValue();
    }

    private void applyLevel(GameOptions o, int lvl) {
        set(o.getCloudRenderMode(), CloudRenderMode.OFF);
        set(o.getEntityShadows(), false);
        set(o.getGraphicsMode(), GraphicsMode.FAST);
        set(o.getBiomeBlendRadius(), 0);

        double entity = lvl >= 3 ? 0.5 : (lvl >= 1 ? Math.min(origEntity, 0.75) : origEntity);
        set(o.getEntityDistanceScaling(), entity);

        ParticlesMode particles;
        if (lvl >= 3) particles = ParticlesMode.MINIMAL;
        else if (lvl >= 2) particles = origParticles.ordinal() >= ParticlesMode.DECREASED.ordinal()
                ? origParticles : ParticlesMode.DECREASED;
        else particles = origParticles;
        set(o.getParticles(), particles);

        set(o.getSimulationDistance(), lvl >= 2 ? Math.min(origSim, 6) : origSim);

        int view = origView < MIN_VIEW ? origView : Math.max(MIN_VIEW, origView - Math.max(0, lvl - 3) * 2);
        set(o.getViewDistance(), view);
    }

    private void restore(MinecraftClient client) {
        if (!baselineApplied) return;
        GameOptions o = client.options;
        set(o.getCloudRenderMode(), origClouds);
        set(o.getEntityShadows(), origShadows);
        set(o.getGraphicsMode(), origGraphics);
        set(o.getBiomeBlendRadius(), origBlend);
        set(o.getEntityDistanceScaling(), origEntity);
        set(o.getParticles(), origParticles);
        set(o.getSimulationDistance(), origSim);
        set(o.getViewDistance(), origView);
        baselineApplied = false;
        level = 0;
    }

    private static <T> void set(SimpleOption<T> option, T value) {
        if (!option.getValue().equals(value)) {
            option.setValue(value);
        }
    }

    private static void msg(MinecraftClient client, String text) {
        if (client.player != null) {
            client.player.sendMessage(Text.literal(text), true);
        }
    }
  }
