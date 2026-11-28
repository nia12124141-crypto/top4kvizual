package com.targetsquare;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgramKeys;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.*;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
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

    private static KeyBinding toggleKey;
    private static KeyBinding colorKey;

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Включить/выключить квадрат",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_SHIFT,
                "TargetSquare"
        ));

        colorKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "Сменить цвет квадрата",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_RIGHT_CONTROL,
                "TargetSquare"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.wasPressed()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal("§d[TargetSquare] §fСтатус: " + (enabled ? "§aВКЛ" : "§cВЫКЛ")), true);
                }
            }
            while (colorKey.wasPressed()) {
                colorIndex = (colorIndex + 1) % COLORS.length;
                if (client.player != null) {
                    client.player.sendMessage(Text.literal("§d[TargetSquare] §fЦвет: §e" + COLOR_NAMES[colorIndex]), true);
                }
            }
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClient && entity instanceof LivingEntity living && entity != player) {
                currentTarget = living;
                lastAttackTime = System.currentTimeMillis();
            }
            return ActionResult.PASS;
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

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;

        float fade = 1.0f;
        if (elapsed > DISPLAY_TIME_MS - 600L) {
            fade = MathHelper.clamp((DISPLAY_TIME_MS - elapsed) / 600.0f, 0.0f, 1.0f);
        }

        float tickDelta = context.tickCounter().getTickDelta(false);
        Vec3d cam = context.camera().getPos();

        double x = MathHelper.lerp(tickDelta, currentTarget.prevX, currentTarget.getX()) - cam.x;
        double y = MathHelper.lerp(tickDelta, currentTarget.prevY, currentTarget.getY()) + currentTarget.getHeight() * 0.55 - cam.y;
        double z = MathHelper.lerp(tickDelta, currentTarget.prevZ, currentTarget.getZ()) - cam.z;

        MatrixStack matrices = context.matrixStack();
        if (matrices == null) return;

        matrices.push();
        matrices.translate(x, y, z);

        matrices.multiply(context.camera().getRotation());
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0f));

        double timeSec = System.currentTimeMillis() / 1000.0;
        float angle = (float) (Math.sin(timeSec * 2.5) * 25.0);
        float pulse = 0.52f + (float) (Math.sin(timeSec * 4.0) * 0.05);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angle));

        int baseRgb = COLORS[colorIndex];
        if (currentTarget.hurtTime > 0) {
            baseRgb = 0xFF2222;
        }

        int r = (baseRgb >> 16) & 0xFF;
        int g = (baseRgb >> 8) & 0xFF;
        int b = baseRgb & 0xFF;
        int alphaMain = (int) (235 * fade);
        int alphaGlow = (int) (85 * fade);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(ShaderProgramKeys.POSITION_COLOR);

        Matrix4f mat = matrices.peek().getPositionMatrix();

        drawBrackets(mat, pulse, 0.075f, r, g, b, alphaGlow);
        drawBrackets(mat, pulse, 0.032f, r, g, b, alphaMain);

        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        matrices.pop();
    }

    private void drawBrackets(Matrix4f mat, float size, float thick, int r, int g, int b, int a) {
        float len = size * 0.42f;
        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);

        // Левый верхний угол
        quad(buf, mat, -size, size - thick, -size + len, size, r, g, b, a);
        quad(buf, mat, -size, size - len, -size + thick, size, r, g, b, a);

        // Правый верхний угол
        quad(buf, mat, size - len, size - thick, size, size, r, g, b, a);
        quad(buf, mat, size - thick, size - len, size, size, r, g, b, a);

        // Левый нижний угол
        quad(buf, mat, -size, -size, -size + len, -size + thick, r, g, b, a);
        quad(buf, mat, -size, -size, -size + thick, -size + len, r, g, b, a);

        // Правый нижний угол
        quad(buf, mat, size - len, -size, size, -size + thick, r, g, b, a);
        quad(buf, mat, size - thick, -size, size, -size + len, r, g, b, a);

        BufferRenderer.drawWithGlobalProgram(buf.end());
    }

    private void quad(BufferBuilder buf, Matrix4f mat, float x1, float y1, float x2, float y2, int r, int g, int b, int a) {
        buf.vertex(mat, x1, y1, 0).color(r, g, b, a);
        buf.vertex(mat, x1, y2, 0).color(r, g, b, a);
        buf.vertex(mat, x2, y2, 0).color(r, g, b, a);
        buf.vertex(mat, x2, y1, 0).color(r, g, b, a);
    }
}
