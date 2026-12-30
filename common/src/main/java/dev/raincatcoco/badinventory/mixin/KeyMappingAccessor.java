package dev.raincatcoco.badinventory.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the currently bound key of a mapping (the field has no public getter in 1.21.1). */
@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
    @Accessor("key")
    com.mojang.blaze3d.platform.InputConstants.Key badinventory$key();

    @Accessor("key")
    void badinventory$setKey(com.mojang.blaze3d.platform.InputConstants.Key key);

    @Accessor("clickCount")
    int badinventory$clickCount();

    @Accessor("clickCount")
    void badinventory$setClickCount(int count);
}
