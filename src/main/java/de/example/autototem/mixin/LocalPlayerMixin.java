package de.example.autototem.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * v5: Totem-Pop (nur Totems aus dem Inventar, nicht aus der Hotbar) -> E, Maus auf Totem, F, Escape, alles im SELBEN Tick (0 ms Verzoegerung).
 * - Reagiert auf jedes Pop (auch mehrere hintereinander, Crystal-PvP).
 * - Tauscht nur, wenn die Offhand wirklich leer ist (kein Rueck-Tausch mehr).
 * - Probiert es jeden Tick neu, bis das Totem in der Offhand ist.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    // Ticks seit zuletzt ein Totem in der Offhand war
    @Unique private int autototem$sinceTotem = 9999;

    @Unique
    private static int autototem$findTotem(LocalPlayer p) {
        // InventoryMenu: 9-35 Inventar (36-44 Hotbar wird bewusst NICHT benutzt)
        for (int i = 9; i <= 35; i++)
            if (p.inventoryMenu.getSlot(i).getItem().is(Items.TOTEM_OF_UNDYING)) return i;
        return -1;
    }

    @Unique
    private static void autototem$setScreen(Minecraft mc, Screen screen) {
        for (String name : new String[] {"setScreen", "setScreenAndShow"}) {
            try {
                Method m = Minecraft.class.getMethod(name, Screen.class);
                m.invoke(mc, screen);
                return;
            } catch (NoSuchMethodException ignored) {
            } catch (Exception e) {
                return;
            }
        }
    }

    // Mauszeiger auf den Slot setzen (nur Optik, Fehler werden ignoriert)
    @Unique
    private static void autototem$moveCursor(Minecraft mc, Screen screen, int slotIndex, LocalPlayer p) {
        try {
            Slot s = p.inventoryMenu.getSlot(slotIndex);
            Class<?> c = screen.getClass();
            int left = 0, top = 0;
            while (c != null) {
                try {
                    Field fl = c.getDeclaredField("leftPos");
                    Field ft = c.getDeclaredField("topPos");
                    fl.setAccessible(true);
                    ft.setAccessible(true);
                    left = fl.getInt(screen);
                    top = ft.getInt(screen);
                    break;
                } catch (NoSuchFieldException e) {
                    c = c.getSuperclass();
                }
            }
            Object window = Minecraft.class.getMethod("getWindow").invoke(mc);
            long handle;
            try {
                handle = (long) window.getClass().getMethod("handle").invoke(window);
            } catch (NoSuchMethodException e) {
                handle = (long) window.getClass().getMethod("getWindow").invoke(window);
            }
            double scale = ((Number) window.getClass().getMethod("getGuiScale").invoke(window)).doubleValue();
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            glfw.getMethod("glfwSetCursorPos", long.class, double.class, double.class)
                .invoke(null, handle, (left + s.x + 8) * scale, (top + s.y + 8) * scale);
        } catch (Throwable ignored) {
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void autototem$tick(CallbackInfo ci) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null) return;

        if (player.getOffhandItem().is(Items.TOTEM_OF_UNDYING)) {
            autototem$sinceTotem = 0;
            return;
        }
        if (autototem$sinceTotem < 9999) autototem$sinceTotem++;

        // Nur nach einem Pop: Offhand war kuerzlich Totem und ist jetzt LEER
        if (autototem$sinceTotem > 40 || !player.getOffhandItem().isEmpty()) return;

        int slot = autototem$findTotem(player);
        if (slot == -1) return;

        InventoryScreen screen = new InventoryScreen(player);
        autototem$setScreen(mc, screen);                 // 1. E: Inventar auf
        autototem$moveCursor(mc, screen, slot, player);  // 2. Maus auf das Totem
        mc.gameMode.handleContainerInput(                // 3. F: Offhand-Tausch
            player.inventoryMenu.containerId, slot, 40, ContainerInput.SWAP, player);
        autototem$setScreen(mc, null);                   // 4. Escape: zu
    }
}
