package com.bettercontent.betterabyssalhorror.mixin;

import com.bettercontent.betterabyssalhorror.client.SleeperView;
import com.bettercontent.betterdeathsdoor.client.LastBodyRenderer;
import com.bettercontent.betterdeathsdoor.network.LastBodiesPacket;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only suppress the consumed owner's duplicate body for viewers who saw that feeding.
 * Don't remove the death site (compass), hide other deaths at that block, or change custody. */
@Mixin(value=LastBodyRenderer.class, remap=false)
abstract class BodyMixin {
    private static final String DRAW = "Lcom/bettercontent/betterdeathsdoor/client/LastBodyRenderer;draw(Lnet/minecraftforge/client/event/RenderLevelStageEvent;Lnet/minecraft/core/GlobalPos;Ljava/lang/String;Lnet/minecraft/resources/ResourceLocation;I)V";

    @WrapWithCondition(method="render", at=@At(value="INVOKE", target=DRAW, ordinal=0), remap=false)
    private static boolean local(RenderLevelStageEvent event, GlobalPos site, String model, ResourceLocation skin, int layers) {
        return !SleeperView.consumed(Minecraft.getInstance().player.getUUID(), site);
    }
    @WrapWithCondition(method="render", at=@At(value="INVOKE", target=DRAW, ordinal=1), remap=false)
    private static boolean remote(RenderLevelStageEvent event, GlobalPos site, String model, ResourceLocation skin, int layers,
                                  @Local LastBodiesPacket.Body body) {
        return !SleeperView.consumed(body.owner(), site);
    }
}
