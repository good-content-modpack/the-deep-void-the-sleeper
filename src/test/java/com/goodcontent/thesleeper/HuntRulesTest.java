package com.goodcontent.thesleeper;

import org.junit.jupiter.api.Test;
import net.minecraft.world.phys.Vec3;
import static org.junit.jupiter.api.Assertions.*;
import static com.goodcontent.thesleeper.HuntRules.*;

class HuntRulesTest {
    @Test void damageEscalatesWithoutOverflow() {
        assertEquals(16,bite(0));
        for (int i=1;i<=8;i++) assertEquals(bite(i-1)*2,bite(i));
        assertEquals(4096,bite(Integer.MAX_VALUE));
        assertTrue(BITE_INTERVAL>10);
    }
    @Test void trackingContinuesThroughTheContactTick() {
        var origin = new Vec3(200, 70, -300);
        var aim = origin;
        for (int tick=1; tick<=WINDUP+REACH; tick++) {
            var moving = origin.add(tick*.35, 0, Math.sin(tick*.2));
            assertFalse(escaped(origin, moving));
            aim = track(aim, moving);
            assertEquals(moving, aim);
        }
        var blink = aim.add(10,0,0);
        assertFalse(catches(track(aim,blink).distanceToSqr(blink),0));
    }
    @Test void cancellationUsesDisplacementFromTheOriginalAttackNotTheMovingAim() {
        var origin = new Vec3(300, 70, -50);
        assertFalse(escaped(origin,origin.add(99.99,0,0)));
        assertTrue(escaped(origin,origin.add(60,0,80)));
        assertTrue(escaped(origin,origin.add(0,101,0)));
    }
    @Test void dodgeOutsideCommittedVolume() {
        assertTrue(catches(4,1.1));
        assertFalse(catches(6,0));
        assertFalse(catches(0,-2));
    }
    @Test void satiationSlowsButDoesNotStop() {
        assertTrue(speed(true)>0 && speed(true)<speed(false));
    }
    @Test void liftClampsAndStopsBeforeEating() {
        for (double height : new double[]{4,28}) {
            assertEquals(0,lifted(-1,height));
            for (int t=0;t<LIFT;t++) assertTrue(lifted(t,height)<=lifted(t+1,height));
            assertEquals(height,lifted(LIFT-1,height));
            assertEquals(height,lifted(LIFT+1000,height));
        }
    }
}
