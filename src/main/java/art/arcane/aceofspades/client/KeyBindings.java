package art.arcane.aceofspades.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

public final class KeyBindings {
  public static final String CATEGORY = "key.categories.aceofspades";
  public static final KeyMapping RELOAD =
      new KeyMapping(
          "key.aceofspades.reload",
          KeyConflictContext.IN_GAME,
          InputConstants.Type.KEYSYM,
          GLFW.GLFW_KEY_R,
          CATEGORY);

  private KeyBindings() {}
}
