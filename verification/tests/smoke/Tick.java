package twprobe.mixin; import twprobe.Probe;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=class_310.class,remap=false)
public abstract class Tick {
    @Inject(method="method_1574",at=@At("TAIL"),require=1)
    private void afterTick(CallbackInfo ci) { Probe.poll((class_310)(Object)this); }
}

