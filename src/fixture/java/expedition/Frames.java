package expedition;

import com.goodcontent.thesleeper.Scene;
import com.goodcontent.thesleeper.client.SleeperView;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="sleeper_check",value=Dist.CLIENT)
public final class Frames {
    private static final Set<String> frames=new HashSet<>();
    @SubscribeEvent public static void capture(TickEvent.RenderTickEvent e) throws Exception {
        if (e.phase!=TickEvent.Phase.END || !Boolean.getBoolean("sleeper.test")) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) return;
        var f=SleeperView.class.getDeclaredField("active"); f.setAccessible(true);
        Scene s=(Scene)f.get(null); if (s==null) return;
        long t=mc.level.getGameTime()-s.since();
        int at=switch(s.phase()) {
            case RISE -> 275; case LIFT -> 95; case REACH -> 26; case CHEW -> 3;
            case FEED -> t>=115 ? 115 : t>=15 ? 5*(int)(t/5) : -1; default -> -1;
        };
        String label=s.phase()+"-"+at;
        if (at<0 || t<at || !frames.add(label)) return;
        try (var im=Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            im.writeToFile(new File(mc.gameDirectory,label+".png"));
            LogUtils.getLogger().info("CHECK FRAME {} age={} watch={} position={}",label,t,mc.player.isSpectator(),mc.player.position());
        }
    }
}
