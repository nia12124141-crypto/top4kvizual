package com.targetsquare;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

public class TargetSquareClient implements ClientModInitializer {

    private static LivingEntity currentTarget = null;
    private static long lastAttackTime = 0L;
    private static final long DISPLAY_TIME_MS = 5000L;

    private static boolean enabled = true;
    private static int colorIndex = 0;
    private static final int[] COLORS = {
            0xD900FF, // Фиолетовый
            0xFF1A1A, // Красный
            0x00E5FF, // Неоново-голубой
            0xFFFFFF  // Белый
    };
    private static final String[] COLOR_NAMES = {"Фиолетовый", "Красный", "Голубой", "Белый"};

    private static KeyMapping toggleKey;
    private static KeyMapping colorKey;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Включить/выключить квадрат",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                "TargetSquare"
        ));

        colorKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "Сменить цвет квадрата",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_CONTROL,
                "TargetSquare"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.displayClientMessage(Component.literal("§d[TargetSquare] §fСтатус: " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), true);
                }
            }
            while (colorKey.consumeClick()) {
                colorIndex = (colorIndex + 1) % COLORS.length;
                if (client.player != null) {
                    client.player.displayClientMessage(Component.literal("§d[TargetSquare] §fЦвет: §e" + COLOR_NAMES[colorIndex]), true);
                }
            }
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide() && entity instanceof LivingEntity living && entity != player) {
                currentTarget = living;
                lastAttackTime = System.currentTimeMillis();
            }
            return InteractionResult.PASS;
        });

        WorldRenderEvents.AFTER_ENTITIES.register(this::renderSquare);
    }

    private void renderSquare(WorldRenderContext context) {
        if (!enabled || currentTarget == null || !currentTarget.isAlive()) return;

        long elapsed = System.currentTimeMillis() - lastAttackTime;
        if (elapsed > DISPLAY_TIME_MS) {
            currentTarget = null;
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        float fade = 1.0f;
        if (elapsed > DISPLAY_TIME_MS - 600L) {
            fade = Mth.clamp((DISPLAY_TIME_MS - elapsed) / 600.0f, 0.0f, 1.0f);
        }

        float tickDelta = context.tickCounter().getGameTimeDeltaPartialTick(false);
        Vec3 cam = context.camera().getPosition();

        double x = Mth.lerp(tickDelta, currentTarget.xo, currentTarget.getX()) - cam.x;
        double y = Mth.lerp(tickDelta, currentTarget.yo, currentTarget.getY()) + currentTarget.getBbHeight() * 0.55 - cam.y;
        double z = Mth.lerp(tickDelta, currentTarget.zo, currentTarget.getZ()) - cam.z;

        PoseStack matrices = context.matrixStack();
        MultiBufferSource consumers = context.consumers();
        if (matrices == null || consumers == null) return;

        matrices.pushPose();
        matrices.translate(x, y, z);

        matrices.mulPose(context.camera().rotation());
        matrices.mulPose(Axis.YP.rotationDegrees(180.0f));

        double timeSec = System.currentTimeMillis() / 1000.0;
        float angle = (float) (Math.sin(timeSec * 2.5) * 25.0);
        float pulse = 0.52f + (float) (Math.sin(timeSec * 4.0) * 0.05);
        matrices.mulPose(Axis.ZP.rotationDegrees(angle));

        int baseRgb = COLORS[colorIndex];
        if (currentTarget.hurtTime > 0) {
            baseRgb = 0xFF2222;
        }

        int r = (baseRgb >> 16) & 0xFF;
        int g = (baseRgb >> 8) & 0xFF;
        int b = baseRgb & 0xFF;
        int alpha = (int) (255 * fade);

        VertexConsumer lines = consumers.getBuffer(RenderType.lines());
        PoseStack.Pose entry = matrices.last();

        drawBracketsLines(entry, lines, pulse, r, g, b, alpha);
        drawBracketsLines(entry, lines, pulse * 0.94f, r, g, b, alpha);

        matrices.popPose();
    }

    private void drawBracketsLines(PoseStack.Pose entry, VertexConsumer buf, float size, int r, int g, int b, int a) {
        float len = size * 0.42f;
        Matrix4f mat = entry.pose();

        // Левый верхний угол
        line(entry, buf, mat, -size, size, -size + len, size, r, g, b, a);
        line(entry, buf, mat, -size, size, -size, size - len, r, g, b, a);

        // Правый верхний угол
        line(entry, buf, mat, size, size, size - len, size, r, g, b, a);
        line(entry, buf, mat, size, size, size, size - len, r, g, b, a);

        // Левый нижний угол
        line(entry, buf, mat, -size, -size, -size + len, -size, r, g, b, a);
        line(entry, buf, mat, -size, -size, -size, -size + len, r, g, b, a);

        // Правый нижний угол
        line(entry, buf, mat, size, -size, size - len, -size, r, g, b, a);
        line(entry, buf, mat, size, -size, size, -size + len, r, g, b, a);
    }

    private void line(PoseStack.Pose entry, VertexConsumer buf, Matrix4f mat, float x1, float y1, float x2, float y2, int r, int g, int b, int a) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float len = Mth.sqrt(dx * dx + dy * dy);
        float nx = len > 0 ? dx / len : 0;
        float ny = len > 0 ? dy / len : 1;

        buf.addVertex(mat, x1, y1, 0).setColor(r, g, b, a).setNormal(entry, nx, ny, 0);
        buf.addVertex(mat, x2, y2, 0).setColor(r, g, b, a).setNormal(entry, nx, ny, 0);
    }
}
