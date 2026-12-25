package com.goodcontent.thesleeper;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SceneTest {
    private static final UUID VICTIM = UUID.fromString("59eb456d-5f0d-47bf-ac3e-395518312f8c");
    private Scene scene(Scene.Phase phase) {
        return new Scene(phase,23455,VICTIM,new Vec3(3200,60,-100),new Vec3(3279,12,-95),28,44,17);
    }
    @Test void everyPhaseRoundTripsForLateViewers() {
        for (var phase : Scene.Phase.values()) {
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var packet=scene(phase);
                packet.write(buf);
                assertEquals(packet,Scene.read(buf));
                assertEquals(0,buf.readableBytes());
            } finally { buf.release(); }
        }
    }
    @Test void twoSniffsOnlyAfterRecognitionAndBeforeSwallowing() {
        var feed=scene(Scene.Phase.FEED);
        for (int t=0;t<HuntRules.FEED;t++) {
            assertEquals(0,scene(Scene.Phase.CHEW).sniff(t));
            double amount=feed.sniff(t);
            assertTrue(amount>=0 && amount<=1);
            assertEquals((t>25 && t<36) || (t>39 && t<54),amount>0);
        }
        assertEquals(1,feed.sniff(30));
        assertEquals(1,feed.sniff(45));
    }
    @Test void scentLingersThenFollowsTheMovingSpectator() {
        var feed=scene(Scene.Phase.FEED);
        var viewer=new Vec3(10,35,5);
        assertEquals(viewer,scene(Scene.Phase.CHEW).scentTarget(viewer,12));
        assertEquals(feed.palm(20).add(0,1.3,0),feed.scentTarget(viewer,20));
        assertEquals(feed.palm(22).add(0,1.3,0),feed.scentTarget(viewer,22));
        assertEquals(5,feed.scentTarget(viewer,23).x,1e-6);
        assertEquals(viewer,feed.scentTarget(viewer,24));
        assertEquals(viewer,feed.scentTarget(viewer,26));
        assertEquals(viewer.reverse(),feed.scentTarget(viewer.reverse(),94));
    }
    @Test void bodyUsesTheLivingRidersLastAnchor() {
        var lift=scene(Scene.Phase.LIFT);
        var chew=scene(Scene.Phase.CHEW);
        var feed=scene(Scene.Phase.FEED);
        assertEquals(Vec3.ZERO,lift.palm(0));
        assertEquals(lift.palm(HuntRules.LIFT),chew.palm(0));
        assertEquals(chew.palm(300),feed.palm(0));
        assertEquals(feed.mouth().add(0,0,-11),feed.palm(90));
    }
}
