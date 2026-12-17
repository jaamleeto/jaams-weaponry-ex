package net.jaams.weaponry_ex.client;

import net.minecraft.client.Minecraft;

/** Builds the resources again (the generated pack: models, textures, names), on the client's thread. */
public final class ClientReload {

    private ClientReload() {
    }

    public static void resources() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.tell(minecraft::reloadResourcePacks);
    }
}
