package com.bettercontent.betterabyssalhorror.client;

import com.bettercontent.betterabyssalhorror.Scene;
import com.bettercontent.betterabyssalhorror.Sleeper;
import com.mojang.blaze3d.vertex.*;
import java.util.EnumSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import static com.bettercontent.betterabyssalhorror.HuntRules.*;

/** An articulated cuboid silhouette, authored in blocks. Negative Z faces the mark. */
final class Giant {
    private static final ModelPart.Cube CUBE = new ModelPart.Cube(0,0,-8,-8,-8,16,16,16,0,0,0,false,64,32,EnumSet.allOf(Direction.class));
    private static final RenderType ROCK = RenderType.entityCutoutNoCull(Sleeper.id("textures/skin.png"));
    // Two opposed fingers on either side of the shoulders, thumb behind the rider.
    private static final double THUMB = -Math.PI/2;
    private static final double[] DIGITS = {-.39,.39,THUMB,Math.PI-.39,Math.PI+.39};
    private static final float SCALE = 1.5f;
    private Vec3 translation;
    private Vec3 anchor(Vec3 point) { return point.subtract(translation).scale(1.0/SCALE); }
    private final PoseStack stack;
    private final MultiBufferSource.BufferSource buffers;
    private VertexConsumer vertices;
    Giant(PoseStack stack, MultiBufferSource.BufferSource buffers) { this.stack=stack; this.buffers=buffers; }

    private void cube(Vec3 p,double x,double y,double z,double shade,Quaternionf angle) {
        stack.pushPose();
        stack.translate(p.x,p.y,p.z);
        if (angle!=null) stack.mulPose(angle);
        stack.scale((float)x,(float)y,(float)z);
        float c=(float)shade;
        CUBE.compile(stack.last(),vertices,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,c*.78f,c*.85f,c,1);
        stack.popPose();
    }
    private void box(Vec3 p,double x,double y,double z,double shade) { cube(p,x,y,z,shade,null); }
    private void bone(Vec3 a,Vec3 b,double width,double depth,double shade) {
        var dir=b.subtract(a);
        if (dir.lengthSqr()<.001) return;
        var q=new Quaternionf().rotationTo(0,1,0,(float)dir.x,(float)dir.y,(float)dir.z);
        cube(a.lerp(b,.5),width,dir.length()+width*.32,depth,shade,q);
    }
    void render(Scene scene, double age) {
        var delta = scene.feet().subtract(scene.mark());
        translation = new Vec3(0,delta.y,delta.horizontalDistance()-84*SCALE);
        vertices=buffers.getBuffer(ROCK);
        stack.pushPose();
        try {
            stack.translate(translation.x,translation.y,translation.z);
            stack.scale(SCALE,SCALE,SCALE);
            pose(scene,age);
        } finally { stack.popPose(); }
        buffers.endBatch(ROCK);
    }
    private void pose(Scene scene, double age) {
        double t = switch(scene.phase()) {
            case SLEEP, CLEAR -> 0;
            case RISE -> age;
            case HUNT -> 390;
            case DIG -> 390+75*Math.min(1,age/WINDUP);
            case REACH -> 465+15*Math.min(1,age/REACH);
            case RETRACT -> 480-90*ramp(age,0,RETRACT);
            case LIFT -> 480+Math.min(LIFT,age);
            case CHEW -> 600;
            case FEED -> 600+age;
        };
        double sit=ramp(t,34,126), stand=ramp(t,132,236);
        double stretch=ramp(t,205,262)-ramp(t,300,381);
        double yawn=ramp(t,233,271)-ramp(t,305,364);
        double notice=ramp(t,360,402);
        double reach=ramp(t,390,473)-ramp(t,745,836);
        double bend=ramp(t,385,492)-ramp(t,759,838);
        double feed=ramp(t,494,626)-ramp(t,758,837);
        double bite=ramp(t,615,676)-ramp(t,721,748);
        if (scene.phase()==Scene.Phase.CHEW) bite=.32+.23*Math.cos(age*Math.PI*2/BITE_INTERVAL);
        double breath=.46*Math.sin((age+scene.since())*.045);
        var hip=new Vec3(0,5+34*stand-10*bend,94-8*bend);
        var shoulder=hip.add(0,1+26*sit+3*stretch+breath-12*bend-9*feed,27*(1-sit)-4*sit+6*stretch-20*bend-12*feed);
        var head=shoulder.add(0,3+10*sit+3*stretch-4*notice,12*(1-sit)-9*sit+stretch-4*notice).lerp(anchor(scene.mouth()),feed);
        bone(hip,shoulder,8,7,.21);
        box(hip,12,7,9,.25);
        for (int i=0;i<4;i++) {
            var rib=hip.lerp(shoulder,.53+i*.13);
            box(rib.add(0,0,-1),12+2*i,2.7,9+i*.6,.31-i*.016);
        }
        bone(shoulder,head.add(0,0,4),6,6,.19);
        for (int side : new int[]{-1,1}) {
            double step=scene.phase()==Scene.Phase.HUNT ? side*Math.sin(scene.stride()*.16) : 0;
            var ankle=new Vec3(side*9,2+Math.max(0,step)*4,84+step*7);
            var knee=new Vec3(side*10,13+7*stand+step,68+18*stand-9*bend+step*3);
            bone(hip.add(side*4,0,0),knee,5,6,.24);
            bone(knee,ankle,4,5,.22);
            box(ankle.add(0,-1,-2),6,4,10,.27);
            var socket=shoulder.add(side*11,0,0);
            bone(shoulder,socket,7,9,.30);
            var elbow=socket.add(side*(3+6*stretch),-2-24*sit, -15+12*stand);
            var palm=new Vec3(side*(18+8*stretch),5+6*stand+3*stretch,65+12*stand);
            if (side==1) {
                elbow=elbow.lerp(new Vec3(21,34,44).lerp(new Vec3(19,52,41),feed),bend);
                var release = ramp(t,704,747);
                var contact = switch (scene.phase()) {
                    case DIG -> new Vec3(0,scene.digHeight(),0);
                    case LIFT, CHEW, FEED -> scene.palm(age);
                    default -> Vec3.ZERO;
                };
                palm=palm.lerp(anchor(contact).add(12*release,5+5*release,-2*release),reach);
            }
            bone(socket,elbow,4.7,5.2,.26);
            bone(elbow,palm,3.6,4.3,.31);
            hand(palm,side,side==1 ? reach : 0,t);
        }
        face(head,stretch,notice,feed,yawn,bite,t);
    }
    private void face(Vec3 head,double stretch,double notice,double feed,double yawn,double bite,double t) {
        double gap=.14+12*yawn+8*bite;
        stack.pushPose();
        stack.translate(head.x,head.y,head.z);
        // From below, raising a horizontal face shows only the underside of the chin.
        // Start chin-to-chest and stretch back to horizontal as the jaw drops.
        stack.mulPose(new Quaternionf().rotateX((float)((-.72+.64*stretch-.10*notice)*(1-feed)-.2*feed))
            .rotateY((float)(.32*(1-notice))));
        box(new Vec3(0,1,4),14,12,8,.24);
        box(new Vec3(0,3.8+gap*.44,-1),14,7.5,10,.32);
        box(new Vec3(0,-1.5-gap*.56,-1),14,3,11,.29);
        box(new Vec3(0,-gap*.06,-1),12,gap+.3,2,.015);
        for (int side : new int[]{-1,1}) {
            box(new Vec3(6.45*side,0,0),1.1,gap+1,5,.22);
            box(new Vec3(5*side,-gap*.56+.42,-5),.9,1.1,1.2,.42);
            box(new Vec3(4*side,gap*.44-.32,-5),1,1.2,1,.39);
        }
        stack.popPose();
        box(head.add(0,-6,4),7+2*(ramp(t,738,751)-ramp(t,751,774)),8,6,.23);
    }
    private void hand(Vec3 palm, int side, double reach, double t) {
        box(palm,6,2.3,5,.35);
        double close=ramp(t,457,487)-ramp(t,683,716);
        for (double angle : DIGITS) {
            var out=new Vec3(Math.cos(angle),0,Math.sin(angle));
            var knuckle=palm.add(out.scale(2.2));
            var middle=knuckle.add(side*.25,-4.8,0);
            var tip=middle.add(-side*.6,-4.3,.8);
            // Fold the short thumb toward the palm, leaving the rider's sightline open.
            double fold = angle == THUMB ? 1 : 0;
            middle=middle.lerp(palm.add(out.scale(5-3.1*close)).add(0,-2.6+fold,0),reach);
            tip=tip.lerp(palm.add(out.scale(6.2-5.3*close)).add(0,-5.3+1.4*close+2*fold,0),reach);
            bone(knuckle,middle,1.15,1.25,.38);
            bone(middle,tip,.87,1,.34);
        }
    }
}
