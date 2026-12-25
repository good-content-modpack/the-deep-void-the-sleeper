package com.goodcontent.thesleeper;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.PacketDistributor;
import static com.goodcontent.thesleeper.Scene.Phase;
import static com.goodcontent.thesleeper.Sleeper.*;

/** Owned by the server thread; only the interrupted-passenger recovery mark survives a restart. */
final class Hunt {
    private static final String RETURN = ID + ":pickup";
    final ServerLevel level;
    private final int delay;
    private final Set<UUID> audience = new HashSet<>();
    private Phase phase;
    private long since, slowUntil, retryAt;
    private UUID target, attacker;
    private long alertUntil;
    // A projectile can remain suspended beyond simulation distance with nonzero velocity.
    private final Set<Projectile> noticed=Collections.newSetFromMap(new WeakHashMap<>());
    private Vec3 mark, feet, attackOrigin;
    private double stride, height, digHeight;
    private Excavation cut;
    private Grip seat;
    private DamageSource biting;
    private boolean changed;
    private int swing;

    Hunt(ServerLevel level, ServerPlayer first, int wakeDelaySeconds) {
        this.level = level;
        delay = wakeDelaySeconds == 0 ? 1200 + level.random.nextInt(601) : wakeDelaySeconds * 20;
        mark = first.position();
        target = first.getUUID();
        Vec3 look = first.getLookAngle().multiply(1,0,1).normalize();
        if (look.lengthSqr() < .5) look = new Vec3(0,0,1);
        feet = surface(mark.add(look.scale(HuntRules.STRIKE_DISTANCE)));
        enter(Phase.SLEEP);
        LOG.info("Sleeper dormant at {} for {} ticks",feet,delay);
    }
    static boolean eligible(ServerPlayer p) {
        return !(p instanceof FakePlayer) && !p.isRemoved() && p.isAlive() && !p.isChangingDimension()
            && (p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL || p.gameMode.getGameModeForPlayer() == GameType.ADVENTURE);
    }
    private ServerPlayer nearest() {
        if (attacker!=null && level.getGameTime()<alertUntil) {
            var p=level.getServer().getPlayerList().getPlayer(attacker);
            if (p!=null && p.level()==level && eligible(p)) return p;
        }
        return level.players().stream().filter(Hunt::eligible)
            .min(Comparator.comparingDouble(p -> p.position().distanceToSqr(feet))).orElse(null);
    }
    // Coarse foot and torso contacts, not a second (killable) boss entity. Leave the
    // projectile and any block impacts to its owning mod; never redirect a committed grip.
    private void noticeAttacks(long now) {
        Vec3 back=feet.subtract(mark).multiply(1,0,1).normalize();
        Vec3 side=new Vec3(back.z,0,-back.x).scale(13.5);
        boolean prone=phase==Phase.SLEEP || phase==Phase.RISE && now-since<130;
        var torso=feet.add(back.scale(prone ? 37 : 12)).add(0,prone ? 9 : 78,0);
        var zones=List.of(new AABB(torso,torso).inflate(12,prone ? 7 : 23,12),
            new AABB(feet.add(side),feet.add(side)).inflate(5,6,8),
            new AABB(feet.subtract(side),feet.subtract(side)).inflate(5,6,8));
        for (var p:level.players()) {
            if (!eligible(p) || !p.swinging || p.swingTime!=1 || p.isUsingItem()
                    || level.getServer().getPlayerList().getPlayer(p.getUUID())!=p) continue;
            Vec3 eye=p.getEyePosition(), end=eye.add(p.getLookAngle().scale(p.getEntityReach()));
            if (zones.stream().anyMatch(z->z.contains(eye) || z.clip(eye,end).isPresent())) {
                alert(p,now); return;
            }
        }
        for (var zone:zones) {
            for (var shot:level.getEntitiesOfClass(Projectile.class,zone)) {
                if (shot.getDeltaMovement().lengthSqr()>.01 && shot.getOwner() instanceof ServerPlayer p
                        && eligible(p) && p.level()==level && noticed.add(shot)) { alert(p,now); return; }
            }
        }
    }
    private void alert(ServerPlayer p,long now) {
        attacker=p.getUUID();
        if (phase==Phase.SLEEP) enter(Phase.RISE);
        alertUntil=now+100+(phase==Phase.RISE ? Math.max(0,HuntRules.WAKE-(now-since)) : 0);
    }
    private Vec3 surface(Vec3 point) {
        var pos = BlockPos.containing(point);
        if (!level.hasChunkAt(pos)) return point;
        double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX(),pos.getZ());
        return y > level.getMinBuildHeight() ? new Vec3(point.x,y,point.z) : point;
    }
    private void enter(Phase next) {
        phase = next;
        since = level.getGameTime();
        changed = true;
        LOG.debug("Sleeper {} target={} tick={}",phase,target,since);
    }
    boolean tick() {
        long now = level.getGameTime();
        if (phase==Phase.SLEEP || phase==Phase.RISE || phase==Phase.HUNT) noticeAttacks(now);
        long age = now-since;
        ServerPlayer victim = level.getServer().getPlayerList().getPlayer(target);
        // The only remaining player may be watching their own final death on a replacement entity.
        if (phase == Phase.FEED) {
            if (age >= HuntRules.FEED) {
                slowUntil = now + HuntRules.SLOW_TICKS;
                enter(Phase.HUNT);
            } else {
                if (level.players().isEmpty() && age > 20) return false;
                sync(now); return true;
            }
        }
        ServerPlayer next = nearest();
        if (next == null) return false;
        if (phase != Phase.HUNT && phase != Phase.SLEEP && phase != Phase.RISE && phase != Phase.RETRACT
                && (victim == null || victim.level()!=level || !eligible(victim))) {
            abort(victim); sync(now); return true;
        }
        if (phase == Phase.DIG || phase == Phase.REACH) {
            if (HuntRules.escaped(attackOrigin, victim.position()) || !canStrike(victim)) {
                abort(victim); sync(now); return true;
            }
            mark = HuntRules.track(mark, victim.position());
        }
        switch (phase) {
            case SLEEP -> { if (age >= delay) enter(Phase.RISE); }
            case RISE -> { if (age >= HuntRules.WAKE) enter(Phase.HUNT); }
            case HUNT -> chase(next,now);
            case DIG -> dig(victim,age);
            case REACH -> { if (age>=HuntRules.REACH) capture(victim); }
            case RETRACT -> { if (age>=HuntRules.RETRACT) enter(Phase.HUNT); }
            case LIFT, CHEW -> carry(victim,age);
            default -> throw new IllegalStateException(phase.name());
        }
        sync(now);
        return true;
    }
    private void chase(ServerPlayer p,long now) {
        target = p.getUUID();
        mark = p.position();
        var delta = feet.subtract(mark).multiply(1,0,1);
        double distance = delta.length();
        // Approach the reach envelope; back away if someone runs between the feet.
        double step = HuntRules.speed(now < slowUntil);
        double travel = Math.max(-step,Math.min(step,HuntRules.STRIKE_DISTANCE-distance));
        Vec3 direction = distance < .001 ? new Vec3(0,0,1) : delta.scale(1/distance);
        feet = feet.add(direction.scale(travel));
        stride += Math.abs(travel);
        if (now % 5 == 0) {
            double dy = surface(feet).y-feet.y;
            feet = feet.add(0,Math.max(-2,Math.min(2,dy)),0);
        }
        if (distance > 88 || distance < 54 || now < retryAt) return;
        if (!canStrike(p)) return;
        attackOrigin = mark;
        cut = new Excavation(level,p.blockPosition());
        digHeight = 0;
        enter(Phase.DIG);
    }
    private boolean canStrike(ServerPlayer p) {
        return level.getWorldBorder().isWithinBounds(p.blockPosition()) && p.getY() >= level.getMinBuildHeight()
                && p.getY() <= level.getMaxBuildHeight()-5;
    }
    private void dig(ServerPlayer p,long age) {
        // Moving the shaft does not reset the windup. Never mine along a teleport path.
        if (!cut.centeredOn(p.blockPosition())) cut = new Excavation(level,p.blockPosition());
        var result = cut.tick(age>=HuntRules.WINDUP && HuntRules.catches(
                mark.subtract(p.position()).horizontalDistanceSqr(),mark.y-p.getY()));
        digHeight = Math.max(0,cut.height()-mark.y);
        if (result == Excavation.Result.WORKING) return;
        if (cut.removed>0) LOG.info("Sleeper excavated {} blocks at {} ({})",cut.removed,mark,result);
        cut = null;
        if (result == Excavation.Result.BLOCKED) {
            retryAt = level.getGameTime()+40;
            enter(Phase.HUNT);
        } else {
            digHeight = 0;
            enter(Phase.REACH);
        }
    }
    private void capture(ServerPlayer p) {
        Vec3 offset = p.position().subtract(mark);
        if (!HuntRules.catches(offset.horizontalDistanceSqr(),offset.y)) { abort(p); return; }
        if (p.isPassenger()) p.stopRiding();
        offset = p.position().subtract(mark);
        double clearance = level.getMaxBuildHeight()-p.getY()-3;
        double rise = Math.min(28,clearance);
        if (!HuntRules.catches(offset.horizontalDistanceSqr(),offset.y) || p.isPassenger() || rise < 2
                || !level.noCollision(p,p.getBoundingBox().expandTowards(0,clearance+2,0))) {
            abort(p); return;
        }
        mark = p.position();
        height = rise;
        seat = new Grip(SEAT.get(),level);
        seat.begin(mark,height);
        if (!level.addFreshEntity(seat) || !p.startRiding(seat,true)) { abort(p); return; }
        CompoundTag home = new CompoundTag();
        home.putDouble("x",mark.x); home.putDouble("y",mark.y); home.putDouble("z",mark.z);
        p.getPersistentData().put(RETURN,home);
        p.fallDistance=0;
        enter(Phase.LIFT);
        LOG.info("Sleeper lifted {} from {}",target,mark);
    }
    boolean carrying(ServerPlayer p) { return seat != null && p.getVehicle()==seat && target.equals(p.getUUID()); }
    private void carry(ServerPlayer p,long age) {
        if (!carrying(p) || seat.isRemoved() || !level.noCollision(p,p.getBoundingBox())) { abort(p); return; }
        p.fallDistance=0;
        if (phase==Phase.LIFT) {
            if (age < HuntRules.LIFT) return;
            swing=0;
            enter(Phase.CHEW);
            age=0;
        }
        // Bound a single immobilization even under permanent invulnerability / death vetoes.
        // An escaped target is pursued again, never forcibly killed.
        if (age >= 400) { abort(p); return; }
        if (age % HuntRules.BITE_INTERVAL == 0) {
            biting = new DamageSource(level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(BITE));
            try {
                p.hurt(biting,HuntRules.bite(swing++));
            } finally { biting=null; }
        }
    }
    void died(ServerPlayer p,DamageSource source) {
        if (!target.equals(p.getUUID()) || seat == null) return;
        p.getPersistentData().remove(RETURN);
        if (phase == Phase.CHEW && biting != null && source == biting) {
            height = p.getY()-mark.y;
            release();
            enter(Phase.FEED);
            LOG.info("Sleeper feeding after {} bites at {}",swing,p.position());
        } else {
            release(); enter(Phase.RETRACT);
        }
    }
    void leaving(ServerPlayer p) {
        audience.remove(p.getUUID());
        if (phase != Phase.FEED && p.getUUID().equals(target) && seat!=null) abort(p);
    }
    private void release() {
        if (seat!=null) { seat.release(); seat=null; }
    }
    private void abort(ServerPlayer victim) {
        cut=null;
        release();
        if (victim!=null) recover(victim);
        retryAt=level.getGameTime() + (level.getGameTime()<slowUntil ? 120 : 40);
        enter(Phase.RETRACT);
    }
    static void recover(ServerPlayer p) {
        var data=p.getPersistentData();
        if (!data.contains(RETURN,10)) return;
        var tag=data.getCompound(RETURN);
        data.remove(RETURN);
        if (!p.isAlive() || p.level().dimension()!=VOID || p.isSpectator()) return;
        var home=new Vec3(tag.getDouble("x"),tag.getDouble("y"),tag.getDouble("z"));
        var offset=home.subtract(p.position());
        p.fallDistance=0;
        if (offset.horizontalDistanceSqr()<9 && Math.abs(offset.y)<=32 && p.level().hasChunkAt(BlockPos.containing(home))
                && p.level().noCollision(p,p.getBoundingBox().move(offset))) {
            p.teleportTo(home.x,home.y,home.z);
        } else if (Math.abs(offset.y)>2 && offset.horizontalDistanceSqr()<9) {
            p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,200,0,false,false));
        }
    }
    private void sync(long now) {
        int interval = phase==Phase.REACH ? 2 : phase==Phase.HUNT || phase==Phase.DIG ? 4 : 20;
        if (!changed && now%interval!=0) return;
        var packet = new Scene(phase,since,target,feet,mark,height,stride,digHeight);
        for (var p : level.getServer().getPlayerList().getPlayers()) {
            if (phase!=Phase.CLEAR && p.level()==level && Math.min(p.position().distanceToSqr(mark),p.position().distanceToSqr(feet))<224*224) {
                CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
                audience.add(p.getUUID());
            } else if (audience.remove(p.getUUID())) {
                CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new Scene(Phase.CLEAR,now,target,feet,mark,0,0,0));
            }
        }
        changed=false;
    }
    void close() {
        if (seat!=null) abort(level.getServer().getPlayerList().getPlayer(target));
        enter(Phase.CLEAR);
        sync(since);
    }
}
