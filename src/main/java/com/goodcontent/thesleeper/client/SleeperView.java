package com.goodcontent.thesleeper.client;

import com.goodcontent.thesleeper.Scene;
import com.goodcontent.thesleeper.Sleeper;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import static com.goodcontent.thesleeper.HuntRules.ramp;
import static com.goodcontent.thesleeper.Scene.Phase;

@Mod.EventBusSubscriber(modid=Sleeper.ID, value=Dist.CLIENT)
public final class SleeperView {
    private static final Map<UUID,BlockPos> consumed = new HashMap<>();
    private static Scene active, old;
    private static long received, last;
    private static PlayerModel<AbstractClientPlayer> wide, slim;
    private static ResourceLocation skin;
    private static boolean narrow;

    @Mod.EventBusSubscriber(modid=Sleeper.ID, value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
    public static class Models {
        @SubscribeEvent public static void setup(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(Sleeper.SEAT.get(), NoopRenderer::new);
        }
        @SubscribeEvent public static void reload(EntityRenderersEvent.AddLayers e) {
            wide = new PlayerModel<>(e.getEntityModels().bakeLayer(ModelLayers.PLAYER),false);
            slim = new PlayerModel<>(e.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM),true);
        }
    }
    public static void accept(Scene scene) {
        var mc = Minecraft.getInstance();
        if (scene.phase()==Phase.CLEAR || mc.level==null || mc.level.dimension()!=Sleeper.VOID) { clear(); return; }
        if (active==null || !active.target().equals(scene.target())) skin=null;
        boolean same = active!=null && active.phase()==scene.phase() && active.since()==scene.since();
        if (!same) last = -1;
        old = same && (scene.phase()==Phase.HUNT || scene.phase()==Phase.DIG || scene.phase()==Phase.REACH) ? active : null;
        active=scene;
        if (scene.phase()==Phase.FEED && !same) {
            consumed.put(scene.target(),BlockPos.containing(scene.mark().add(0,scene.reachHeight(),0)));
        }
        received=mc.level.getGameTime();
    }
    private static void clear() { old=null; active=null; skin=null; }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); consumed.clear(); }
    public static boolean consumed(UUID owner, GlobalPos site) {
        return site.dimension()==Sleeper.VOID && site.pos().equals(consumed.get(owner));
    }
    private static void cue(Minecraft mc,long age,int at,String name,Vec3 pos) {
        if (last<at && age>=at && age-at<10) {
            var sound = SoundEvent.createVariableRangeEvent(Sleeper.id(name));
            mc.getSoundManager().play(new SimpleSoundInstance(sound,SoundSource.HOSTILE,1,1,RandomSource.create(),pos.x,pos.y,pos.z));
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || active==null) return;
        Minecraft mc=Minecraft.getInstance();
        if (mc.level==null || mc.level.dimension()!=Sleeper.VOID || mc.level.getGameTime()-received>60) { clear(); return; }
        if (mc.getConnection()==null) return;
        var info = mc.getConnection().getPlayerInfo(active.target());
        if (info!=null && (active.phase()!=Phase.FEED || skin==null)) {
            skin=info.getSkinLocation(); narrow="slim".equals(info.getModelName());
        }
        long age=mc.level.getGameTime()-active.since();
        switch (active.phase()) {
            case RISE -> cue(mc,age,202,"yawn",active.feet().add(0,42,0));
            case REACH -> cue(mc,age,14,"grasp",active.mark());
            case FEED -> cue(mc,age,133,"gulp",active.mark().add(0,active.reachHeight(),0));
        }
        last=age;
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent e) {
        if (active==null || e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.level.dimension()!=Sleeper.VOID) return;
        double now=mc.level.getGameTime()+e.getPartialTick();
        double age=Math.max(0,now-active.since());
        int interval = active.phase()==Phase.REACH ? 2 : 4;
        Scene scene=old==null ? active : old.blend(active,Math.min(1,Math.max(0,(now-received)/interval)));
        var origin=scene.mark().subtract(e.getCamera().getPosition());
        var axis=scene.feet().subtract(scene.mark());
        var stack=e.getPoseStack();
        stack.pushPose();
        try {
            stack.translate(origin.x,origin.y,origin.z);
            float yaw=(float)Math.atan2(axis.x,axis.z);
            stack.mulPose(new Quaternionf().rotateY(yaw));
            // The feeding double isn't an entity. Follow the victim's actual viewpoint,
            // never the observing client's camera when another player was taken.
            var target=mc.level.getPlayerByUUID(scene.target());
            var scent=scene.mark().add(0,1.62,0);
            if (target!=null && (scene.phase()!=Phase.FEED || target.isSpectator())) {
                scent=target==mc.player ? e.getCamera().getPosition() : target.getEyePosition(e.getPartialTick());
            } else if (scene.phase()==Phase.FEED) {
                scent=scene.mark().add(0,scene.reachHeight()+1.62,0);
            }
            var buffers=mc.renderBuffers().bufferSource();
            new Giant(stack,buffers).render(scene,age,scent.subtract(scene.mark()).yRot(-yaw));
            if (scene.phase()==Phase.FEED && skin!=null && age<133) body(stack,buffers,scene,age);
        } finally { stack.popPose(); }
    }
    private static void body(PoseStack stack,MultiBufferSource.BufferSource buffers,Scene scene,double age) {
        double drop=ramp(age,98,133);
        var pos=scene.palm(age).add(0,.72,0).lerp(scene.mouth().add(0,-1,2),drop)
            .add(0,1.1*Math.sin(Math.PI*drop),0);
        stack.pushPose();
        try {
            stack.translate(pos.x,pos.y,pos.z);
            stack.mulPose(new Quaternionf().rotateY(.55f).rotateZ((float)(.26*Math.sin(age*.095)+1.2*drop)));
            stack.scale(-.94f,-.94f,.94f);
            stack.translate(0,-.5,0);
            var model=narrow ? slim : wide;
            model.young=false; model.head.xRot=.7f; model.rightArm.zRot=.23f; model.leftArm.zRot=-.19f;
            model.leftLeg.xRot=.16f; model.rightLeg.xRot=-.1f;
            model.hat.copyFrom(model.head); model.rightSleeve.copyFrom(model.rightArm); model.leftSleeve.copyFrom(model.leftArm);
            model.leftPants.copyFrom(model.leftLeg); model.rightPants.copyFrom(model.rightLeg);
            var type=RenderType.entityCutoutNoCull(skin);
            model.renderToBuffer(stack,buffers.getBuffer(type),LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,1,1,1,1);
            buffers.endBatch(type);
        } finally { stack.popPose(); }
    }
}
