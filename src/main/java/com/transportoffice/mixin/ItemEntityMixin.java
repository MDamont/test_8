package com.transportoffice.mixin;

import com.transportoffice.Carry;
import com.transportoffice.CrateItem;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ящики с земли не попадают в инвентарь: либо в руки (если можно), либо остаются лежать. */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    @Inject(method = "onPlayerCollision", at = @At("HEAD"), cancellable = true, require = 0)
    private void transportOffice$pickup(PlayerEntity player, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        ItemStack st = self.getStack();
        if (!(st.getItem() instanceof CrateItem) || player.isCreative()) return;
        ci.cancel();
        if (self.getWorld().isClient || !(player instanceof ServerPlayerEntity sp)) return;
        String err = null;
        while (!st.isEmpty()) {
            ItemStack one = st.copyWithCount(1);
            err = Carry.canTake(sp, one);
            if (err != null) break;
            Carry.add(sp, one);
            st.decrement(1);
        }
        if (st.isEmpty()) self.discard();
        else if (err != null && sp.age % 20 == 0) sp.sendMessage(Text.literal(err).formatted(Formatting.RED), true);
    }
}
