package net.peregrine.client.v26_2.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.peregrine.client.v26_2.SkeletonDraw;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** In 26.3 the hand renderer submits a prepared item state. Keep its arm pose and lighting. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class PickaxeLookMixin {
    @WrapWithCondition(method = "submitArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
    private boolean dart$drawItem(ItemStackRenderState item, PoseStack pose, SubmitNodeCollector collector,
                                  int light, int overlay, int outline, @Local(argsOnly = true) ItemStack stack,
                                  @Local HumanoidArm arm) {
        ItemDisplayContext context = arm == HumanoidArm.LEFT
                ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        return !SkeletonDraw.pickaxe(stack, context, pose, collector, light, overlay);
    }
}
