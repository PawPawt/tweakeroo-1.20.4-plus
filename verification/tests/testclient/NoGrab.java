package twprobe.mixin;
import net.minecraft.class_312;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only the isolated invisible probe window must not try to capture the desktop cursor. */
@Mixin(value=class_312.class,remap=false)
public abstract class NoGrab {
    @Inject(method="method_1612",at=@At("HEAD"),cancellable=true,require=1)
    private void hiddenWindow(CallbackInfo ci){ci.cancel();}
}
