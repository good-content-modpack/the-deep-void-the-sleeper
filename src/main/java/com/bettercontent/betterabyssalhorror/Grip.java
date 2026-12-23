package com.bettercontent.betterabyssalhorror;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The only physical part of the Sleeper. A transient, non-steerable passenger anchor. */
public final class Grip extends Entity {
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(Grip.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> BASE = SynchedEntityData.defineId(Grip.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RISE = SynchedEntityData.defineId(Grip.class, EntityDataSerializers.FLOAT);
    boolean releasing;

    public Grip(EntityType<? extends Grip> type, Level level) {
        super(type,level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }
    @Override protected void defineSynchedData() {
        entityData.define(START,-1L); entityData.define(BASE,0f); entityData.define(RISE,0f);
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public boolean dismountsUnderwater() { return false; }
    @Override protected boolean canAddPassenger(Entity passenger) { return !isVehicle(); }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger) { return position(); }
    @Override protected void positionRider(Entity rider, MoveFunction move) {
        if (hasPassenger(rider)) move.accept(rider,getX(),getY(),getZ());
    }
    void begin(Vec3 pos, double height) {
        setPos(pos);
        entityData.set(BASE,(float)pos.y);
        entityData.set(RISE,(float)height);
        entityData.set(START,level().getGameTime());
    }
    @Override public void tick() {
        super.tick();
        long start = entityData.get(START);
        if (start == -1) return;
        if (!level().isClientSide && !isVehicle()) { discard(); return; }
        double dy = HuntRules.lifted(level().getGameTime()-start, entityData.get(RISE));
        setPos(getX(),entityData.get(BASE)+dy,getZ());
    }
    void release() {
        releasing = true;
        ejectPassengers();
        discard();
    }
}
