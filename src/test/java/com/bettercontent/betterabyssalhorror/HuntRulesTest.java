package com.bettercontent.betterabyssalhorror;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.bettercontent.betterabyssalhorror.HuntRules.*;

class HuntRulesTest {
    @Test void damageEscalatesWithoutOverflow() {
        assertEquals(16,bite(0));
        for (int i=1;i<=8;i++) assertEquals(bite(i-1)*2,bite(i));
        assertEquals(4096,bite(Integer.MAX_VALUE));
        assertTrue(BITE_INTERVAL>10);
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
