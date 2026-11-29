package com.justaluckyblock.client;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Solo cliente: botón "Config" del mod y datos que llegan del servidor. */
public final class ClientHooks {
    private ClientHooks() {}

    public static void init(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> LuckyScreen.open(parent));
    }

    public static void onData(JsonObject o) {
        Minecraft mc = Minecraft.getInstance();
        if (o.has("kind") && "open".equals(o.get("kind").getAsString())) mc.setScreen(LuckyScreen.open(null));
        else if (mc.screen instanceof LuckyScreen s) s.onData(o);
    }
}
