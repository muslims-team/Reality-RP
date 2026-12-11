package gg.realityrp.mod.mixin;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import org.apache.commons.lang3.ArrayUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.List;

@Mixin(KeyBindsList.class)
public abstract class KeyBindsListMixin {

    @Redirect(
            method = "<init>",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/apache/commons/lang3/ArrayUtils;clone([Ljava/lang/Object;)[Ljava/lang/Object;"
            )
    )
    private Object[] realityrp$hideHotbarSlots6To9(Object[] array) {
        Object[] cloned = ArrayUtils.clone(array);
        if (!(cloned instanceof KeyMapping[] mappings)) {
            return cloned;
        }
        List<KeyMapping> filtered = new ArrayList<>(mappings.length);
        for (KeyMapping km : mappings) {
            String name = km.getName();
            if ("key.hotbar.6".equals(name)
                    || "key.hotbar.7".equals(name)
                    || "key.hotbar.8".equals(name)
                    || "key.hotbar.9".equals(name)) {
                continue;
            }
            filtered.add(km);
        }
        return filtered.toArray(new KeyMapping[0]);
    }
}
