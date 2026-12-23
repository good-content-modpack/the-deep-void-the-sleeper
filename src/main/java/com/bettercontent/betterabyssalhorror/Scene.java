package com.bettercontent.betterabyssalhorror;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** Authoritative world anchors, not animation bones. No client-to-server messages. */
public record Scene(Phase phase, long since, UUID target, Vec3 feet, Vec3 mark, double reachHeight,
                    double stride, double digHeight) {
    public enum Phase { SLEEP, RISE, HUNT, DIG, REACH, RETRACT, LIFT, CHEW, FEED, CLEAR }

    public void write(FriendlyByteBuf out) {
        out.writeEnum(phase); out.writeLong(since); out.writeUUID(target);
        put(out, feet); put(out, mark);
        out.writeDouble(reachHeight).writeDouble(stride).writeDouble(digHeight);
    }
    public static Scene read(FriendlyByteBuf in) {
        return new Scene(in.readEnum(Phase.class), in.readLong(), in.readUUID(), get(in), get(in),
            in.readDouble(), in.readDouble(), in.readDouble());
    }
    private static void put(FriendlyByteBuf out, Vec3 pos) { out.writeDouble(pos.x).writeDouble(pos.y).writeDouble(pos.z); }
    private static Vec3 get(FriendlyByteBuf in) { return new Vec3(in.readDouble(), in.readDouble(), in.readDouble()); }
    public Scene blend(Scene next, double fraction) {
        return new Scene(next.phase, next.since, next.target, feet.lerp(next.feet, fraction), mark.lerp(next.mark, fraction),
            next.reachHeight, stride+(next.stride-stride)*fraction, digHeight+(next.digHeight-digHeight)*fraction);
    }
    public Vec3 mouth() { return new Vec3(0,reachHeight+7,34); }
    public Vec3 palm(double age) {
        double y = phase == Phase.LIFT ? HuntRules.lifted(age,reachHeight) : reachHeight;
        return new Vec3(0,y,0).lerp(mouth().add(0,0,-11), phase == Phase.FEED ? HuntRules.ramp(age,4,85) : 0);
    }
}
