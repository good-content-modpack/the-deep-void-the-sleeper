package com.bettercontent.betterabyssalhorror;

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
