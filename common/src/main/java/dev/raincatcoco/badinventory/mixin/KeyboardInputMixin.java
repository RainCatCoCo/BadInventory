package dev.raincatcoco.badinventory.mixin;

import dev.raincatcoco.badinventory.client.ClientLoop;
import dev.raincatcoco.badinventory.client.RadialScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Movement keeps working while the radial is open.
 *
 * <p>Opening any screen calls {@code KeyMapping.releaseAll()}, and while a screen is open the
 * mappings are no longer updated, so the player would stop dead. The radial is meant to be used
 * while running, so its input is read straight from the keyboard here instead of from the
 * mappings.</p>
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void badinventory$keepMoving(boolean movingSlowly, float sneakSpeed, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof RadialScreen)) {
            return;
        }
        Input self = (Input) (Object) this;
        self.up = ClientLoop.physicallyHeld(minecraft.options.keyUp);
        self.down = ClientLoop.physicallyHeld(minecraft.options.keyDown);
        self.left = ClientLoop.physicallyHeld(minecraft.options.keyLeft);
        self.right = ClientLoop.physicallyHeld(minecraft.options.keyRight);
        self.jumping = ClientLoop.physicallyHeld(minecraft.options.keyJump);
        self.shiftKeyDown = ClientLoop.physicallyHeld(minecraft.options.keyShift);
        self.forwardImpulse = impulse(self.up, self.down);
        self.leftImpulse = impulse(self.left, self.right);
        if (movingSlowly) {
            self.leftImpulse *= sneakSpeed;
            self.forwardImpulse *= sneakSpeed;
        }
    }

    private static float impulse(boolean positive, boolean negative) {
        if (positive == negative) {
            return 0.0F;
        }
        return positive ? 1.0F : -1.0F;
    }
}
