package net.jaams.weaponry_ex.client;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** The language the game is shown in. Client only: code shared with a server reaches it behind a check of the side. */
@OnlyIn(Dist.CLIENT)
public final class ClientLanguage {

    private ClientLanguage() {
    }

    public static String code() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.options == null ? "en_us" : minecraft.options.languageCode;
    }
}
