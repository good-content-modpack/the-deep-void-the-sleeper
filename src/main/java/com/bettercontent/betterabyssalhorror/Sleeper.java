package com.bettercontent.betterabyssalhorror;

import com.bettercontent.betterabyssalhorror.client.SleeperView;
import com.bettercontent.betterdeathsdoor.api.event.InjuryEvent;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.*;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.registries.*;
import org.slf4j.Logger;

@Mod(Sleeper.ID)
public final class Sleeper {
    public static final String ID = "better_abyssal_horror";
    public static final ResourceKey<Level> VOID = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("the_deep_void:deep_void"));
    static final Logger LOG = LogUtils.getLogger();
    static final ResourceKey<DamageType> BITE = ResourceKey.create(Registries.DAMAGE_TYPE, id("consumption"));
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    public static final RegistryObject<EntityType<Grip>> SEAT = TYPES.register("grip", () -> EntityType.Builder
        .<Grip>of(Grip::new,MobCategory.MISC).sized(.1f,.1f).noSummon().noSave().clientTrackingRange(10).updateInterval(1).build(ID+":grip"));
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(id("hunt"), () -> "1", "1"::equals, "1"::equals);
    private final ForgeConfigSpec.BooleanValue enabled;
    private final ForgeConfigSpec.IntValue wakeDelaySeconds;
    private Hunt hunt;

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID,path); }
    public Sleeper(FMLJavaModLoadingContext context) {
        TYPES.register(context.getModEventBus());
        var spec = new ForgeConfigSpec.Builder();
        enabled = spec.comment("Enable lethal Deep Void expeditions. Permanently breaks terrain, builds, machines and containers. Back up first!")
            .define("enabled",false);
        wakeDelaySeconds = spec.comment("Seconds before the Sleeper starts rising in a new encounter. 0 = random 60-90 seconds. Attacks can wake it early.")
            .defineInRange("wakeDelaySeconds", 0, 0, Integer.MAX_VALUE / 20);
        context.registerConfig(ModConfig.Type.SERVER,spec.build());
        CHANNEL.messageBuilder(Scene.class,0,NetworkDirection.PLAY_TO_CLIENT).encoder(Scene::write).decoder(Scene::read)
            .consumerMainThread((scene, ctx) -> SleeperView.accept(scene)).add();
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var level = event.getServer().getLevel(VOID);
        if (hunt != null && (level != hunt.level || !enabled.get())) reset();
        if (level == null || !enabled.get()) return;
        if (hunt == null) {
            var first = level.players().stream().filter(Hunt::eligible).findFirst().orElse(null);
            if (first == null) return;
            hunt = new Hunt(level,first,wakeDelaySeconds.get());
        }
        if (!hunt.tick()) reset();
    }
    @SubscribeEvent public void died(InjuryEvent.FinalDeath e) {
        if (hunt != null && e.getEntity() instanceof ServerPlayer player) hunt.died(player,e.source());
    }
    @SubscribeEvent public void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (hunt != null && e.getEntity() instanceof ServerPlayer p) hunt.leaving(p);
    }
    @SubscribeEvent public void changed(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (hunt != null && e.getEntity() instanceof ServerPlayer p && e.getFrom() == VOID) hunt.leaving(p);
    }
    @SubscribeEvent public void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Hunt.recover(p);
    }
    @SubscribeEvent public void dismount(EntityMountEvent e) {
        // Cancel voluntary sneak only. Never veto death, teleport or the server releasing the grip.
        if (e.isDismounting() && e.getEntityBeingMounted() instanceof Grip grip && !grip.releasing
                && !grip.isRemoved() && e.getEntityMounting() instanceof ServerPlayer p && p.isShiftKeyDown()
                && p.isAlive() && !p.isChangingDimension() && hunt != null && hunt.carrying(p)) e.setCanceled(true);
    }
    @SubscribeEvent public void shutdown(ServerStoppingEvent e) { reset(); }
    private void reset() {
        if (hunt != null) hunt.close();
        hunt = null;
    }
}
