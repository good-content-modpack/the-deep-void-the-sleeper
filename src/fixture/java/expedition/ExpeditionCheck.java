package expedition;

import com.goodcontent.thesleeper.*;
import com.goodcontent.deathsdoor.api.event.InjuryEvent;
import com.goodcontent.scoutyourspawn.integration.OnboardingIntegration;
import com.goodcontent.scoutyourspawn.respawn.PersonalRespawnService;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import java.util.UUID;

/** Not in the gameplay jar. Observe production timers/attacks; no calls to the AI, damage or watch handlers. */
@Mod("sleeper_check")
public final class ExpeditionCheck {
    private static final Logger LOG=LogUtils.getLogger();
    private static final String SNACK="Snack", OBSERVER="Witness";
    private long start=-1, clock=-1, death=-1, lift=-1;
    private int y, broken, perTick, maxBlocks, diamonds, gold, attempts, next, age, machines, canisters;
    private static final ResourceLocation MACHINE=ResourceLocation.parse("pneumaticcraft:charging_station");
    private static final ResourceLocation CANISTER=ResourceLocation.parse("pneumaticcraft:air_canister");
    private long beginNanos, peakDigNanos;
    private boolean veto, dodged, door, watch, failed, passed, vetoDeath;
    private UUID first;
    private Scene.Phase previous;
    private double startHeight;
    private boolean active(MinecraftServer server) {
        return server.isDedicatedServer() && "127.0.0.1".equals(server.getLocalIp()) && "sleeper-check".equals(server.getWorldData().getLevelName());
    }
    public ExpeditionCheck() {
        if (Boolean.getBoolean("sleeper.test")) MinecraftForge.EVENT_BUS.register(this);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public void onboard(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !active(p.server)) return;
        if (!OnboardingIntegration.hasCompletedOnboarding(p)) {
            p.getPersistentData().putBoolean(OnboardingIntegration.ONBOARDING_COMPLETE_TAG,true);
            PersonalRespawnService.INSTANCE.assignCurrentLocation(p);
        }
    }
    private void position(ServerPlayer p,ServerLevel level,boolean mark) {
        int x=mark?0:22,z=mark?0:-25;
        p.teleportTo(level,x+.5,y,z+.5,mark?0:27,mark?-28:-21);
        p.connection.resetPosition();
    }
    private void start(ServerLevel level,ServerPlayer a,ServerPlayer b) {
        var server=level.getServer();
        level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true,server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
        y=Math.max(67,level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,0,0)+1);
        for (int i=-5;i<=5;i++) for (int j=-5;j<=5;j++) {
            level.setBlockAndUpdate(new BlockPos(i,y-1,j),Blocks.DEEPSLATE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(i+22,y-1,j-25),Blocks.DEEPSLATE.defaultBlockState());
            for(int k=0;k<9;k++) {
                level.setBlockAndUpdate(new BlockPos(i,y+k,j),Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(i+22,y+k,j-25),Blocks.AIR.defaultBlockState());
            }
        }
        for(int k=4;k<=7;k++) for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++)
            level.setBlockAndUpdate(new BlockPos(x,y+k,z),Blocks.STONE.defaultBlockState());
        var chest=new BlockPos(0,y+6,0); var furnace=new BlockPos(1,y+5,1);
        level.setBlockAndUpdate(chest,Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(furnace,Blocks.FURNACE.defaultBlockState());
        ((Container)level.getBlockEntity(chest)).setItem(0,new ItemStack(Items.DIAMOND,7));
        ((Container)level.getBlockEntity(furnace)).setItem(0,new ItemStack(Items.GOLD_INGOT,5));
        var station=new BlockPos(-1,y+5,0);
        level.setBlockAndUpdate(station,ForgeRegistries.BLOCKS.getValue(MACHINE).defaultBlockState());
        var handler=level.getBlockEntity(station).getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElseThrow();
        var tank=new ItemStack(ForgeRegistries.ITEMS.getValue(CANISTER));
        check(!tank.isEmpty() && handler.insertItem(0,tank,false).isEmpty() && handler.getStackInSlot(0).getCount()==1,"load charging station");
        b.getInventory().add(new ItemStack(Items.EMERALD,9));
        position(a,level,true); position(b,level,false);
        first=a.getUUID(); start=level.getGameTime();
        LOG.info("CHECK entered Deep Void at y={} tick={}",y,start);
    }
    @SubscribeEvent public void breakCheck(BlockEvent.BreakEvent e) {
        if (start<0 || !(e.getPlayer() instanceof FakePlayer) || !e.getPlayer().getScoreboardName().equals("[Sleeper]")) return;
        long now=e.getPlayer().level().getGameTime();
        if (clock!=now) { perTick=0;clock=now; }
        if (!veto) { veto=true; e.setCanceled(true); LOG.info("CHECK veto {}",e.getPos()); return; }
        broken++; maxBlocks=Math.max(maxBlocks,++perTick);
        check(perTick<=4,"excavation budget");
    }
    @SubscribeEvent public void spawned(EntityJoinLevelEvent e) {
        if (start<0 || !(e.getEntity() instanceof ItemEntity item) || e.getLevel().dimension()!=Sleeper.VOID) return;
        var stack=item.getItem();
        if (stack.is(Items.DIAMOND)) diamonds+=stack.getCount();
        if (stack.is(Items.GOLD_INGOT)) gold+=stack.getCount();
        if (MACHINE.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) machines+=stack.getCount();
        if (CANISTER.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) canisters+=stack.getCount();
    }
    @SubscribeEvent public void attack(LivingAttackEvent e) {
        if (start<0 || !e.getSource().getMsgId().equals("the_sleeper.consumption")) return;
        check(e.getAmount()==Math.min(4096,16<<Math.min(attempts,8)),"bite damage");
        attempts++;
        LOG.info("CHECK bite {} dmg={} health={}",attempts,e.getAmount(),e.getEntity().getHealth());
    }
    @SubscribeEvent public void entered(InjuryEvent.EnteredDoor e) {
        if (start>=0 && e.source().getMsgId().equals("the_sleeper.consumption")) door=true;
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public void veto(LivingDeathEvent e) {
        if (start>=0 && !vetoDeath && e.getSource().getMsgId().equals("the_sleeper.consumption")) {
            vetoDeath=true; e.setCanceled(true); LOG.info("CHECK canceled one death attempt");
        }
    }
    @SubscribeEvent public void confirmed(InjuryEvent.FinalDeath e) {
        if (start<0) return;
        check(e.getEntity().getScoreboardName().equals(SNACK) && door && vetoDeath && attempts>=3,"no ordinary Door transition");
        check(death==-1 && e.source().getMsgId().equals("the_sleeper.consumption"),"unexpected final death");
        death=e.getEntity().level().getGameTime();
        check(e.getEntity().getY()-startHeight>27,"not physically lifted");
    }
    private void check(boolean ok,String message) {
        if (!ok && !failed) { failed=true; LOG.error("CHECK FAILED {}",message); }
    }
    private static Object field(Object owner,String name) throws ReflectiveOperationException {
        var f=owner.getClass().getDeclaredField(name); f.setAccessible(true);return f.get(owner);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST) public void before(TickEvent.ServerTickEvent e) {
        if (e.phase==TickEvent.Phase.END) beginNanos=System.nanoTime();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST) public void tick(TickEvent.ServerTickEvent e) throws ReflectiveOperationException {
        var server=e.getServer();
        if (e.phase!=TickEvent.Phase.END || !active(server) || failed || passed) return;
        var level=server.getLevel(Sleeper.VOID);
        var a=server.getPlayerList().getPlayerByName(OBSERVER);
        var b=server.getPlayerList().getPlayerByName(SNACK);
        if (a==null || b==null) return;
        if (start<0) { if (++age>100) start(level,a,b); return; }
        long now=level.getGameTime();
        if (clock==now) peakDigNanos=Math.max(peakDigNanos,System.nanoTime()-beginNanos);
        var hunt=field(ModList.get().getModContainerById(Sleeper.ID).orElseThrow().getMod(),"hunt");
        if (hunt==null) { check(now-start<5,"encounter missing"); return; }
        var phase=(Scene.Phase)field(hunt,"phase");
        if (phase==Scene.Phase.RISE) {
            long age=now-(long)field(hunt,"since");
            if (age==160) {
                var arrow=new net.minecraft.world.entity.projectile.Arrow(level,a);
                var feet=(net.minecraft.world.phys.Vec3)field(hunt,"feet");
                arrow.setPos(feet.add(0,78,12));
                arrow.setDeltaMovement(0,1,0);
                check(level.addFreshEntity(arrow),"spawn attention probe");
            }
            if (age==162) {
                check(a.getUUID().equals(field(hunt,"attacker")),"missed projectile attention");
                LOG.info("CHECK projectile attention");
            }
        }
        if (phase==Scene.Phase.REACH && !dodged && now-(long)field(hunt,"since")==HuntRules.REACH-1) {
            var aim=(net.minecraft.world.phys.Vec3)field(hunt,"mark");
            check(first.equals(field(hunt,"target")) && aim.distanceToSqr(a.position())<1,
                    "reach failed to track original player through movement");
            // A last-tick teleport genuinely outruns the hand, unlike ordinary movement.
            position(a,level,false); dodged=true;
        }
        if (phase!=previous) {
            LOG.info("CHECK {} +{} target={} broke={} drops={}/{}",phase,now-start,field(hunt,"target"),broken,diamonds,gold);
            previous=phase;
            if (phase==Scene.Phase.RISE) {
                if (Boolean.getBoolean("sleeper.trailer")) {
                    check((int)field(hunt,"delay")==400 && now-start==401,"trailer wake interval");
                } else check(now-start>=1200 && now-start<=1802,"wake interval");
            }
            if (phase==Scene.Phase.REACH && !dodged) {
                check(veto && broken==36 && diamonds==7 && gold==5,"veto or container contents");
                LOG.info("CHECK machine={} canister={} peak END event span={}us",machines,canisters,peakDigNanos/1000);
                check(machines==1 && canisters==1,"charging station and contents dropped once");
                check(first.equals(field(hunt,"target")),"wrong nearest");
                a.teleportTo(level,4.5,y,.5f,0,-28); a.connection.resetPosition();
                position(b,level,true);
            }
            if (phase==Scene.Phase.RETRACT && death==-1) next++;
            if (phase==Scene.Phase.LIFT && death==-1) {
                check(next==1 && b.getVehicle() instanceof Grip && !a.isPassenger(),"failed dodge or retarget");
                startHeight=b.getY(); lift=now;
            }
            if (phase==Scene.Phase.FEED) check(death>lift && lift>0 && !b.isPassenger(),"feeding before accepted death");
        }
        if (death!=-1 && b.isSpectator() && b.level()==level && b.isAlive()) {
            watch=true;
            if (phase==Scene.Phase.FEED) {
                long elapsed=now-(long)field(hunt,"since");
                // Reframe the real spectator, never the feeding double or the head pose.
                // Leave the first camera stationary across recognition, then compare both sides.
                record View(int x,int height,int z,float pitch) {}
                View v=switch ((int)elapsed) {
                    case 6 -> new View(-16,43,-4,20);
                    case 36 -> new View(16,43,-4,14);
                    case 51 -> new View(-19,43,3,14);
                    case 66 -> new View(0,51,0,23);
                    case 81 -> new View(-16,49,1,21);
                    case 96 -> new View(15,42,0,11);
                    case 106 -> new View(-14,44,4,15);
                    default -> null;
                };
                if (v!=null) {
                    float yaw=(float)Math.toDegrees(Math.atan2(v.x(),(elapsed<51 ? 17 : 23)-v.z()));
                    b.teleportTo(level,v.x()+.5,y+v.height(),v.z()+.5,yaw,v.pitch());
                    b.connection.resetPosition();
                }
            }
        }
        if (death!=-1 && now-death>240 && a.getVehicle() instanceof Grip && a.getY()>y+6) {
            check(watch && b.getInventory().countItem(Items.EMERALD)==9,"spectator or retained gear");
            check((long)field(hunt,"slowUntil")>now,"no satiation");
            if (!failed) {
                passed=true;
                LOG.info("CHECK PASSED two clients; breaks={} max/tick={} bites={} watch={} second victim mounted",broken,maxBlocks,attempts,watch);
            }
        }
        check(now-start<3650,"timeout");
    }
}
