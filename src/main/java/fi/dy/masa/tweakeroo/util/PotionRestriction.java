package fi.dy.masa.tweakeroo.util;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import fi.dy.masa.malilib.util.restrictions.UsageRestriction;
import fi.dy.masa.tweakeroo.Tweakeroo;

public class PotionRestriction extends UsageRestriction<StatusEffect>
{
    @Override
    protected void setValuesForList(Set<StatusEffect> set, List<String> names)
    {
        for (String name : names)
        {
            Identifier id = Identifier.tryParse(name);
            Optional<StatusEffect> opt = id == null ? Optional.empty() : Registries.STATUS_EFFECT.getOrEmpty(id);

            if (opt.isPresent())
            {
                set.add(opt.get());
            }
            else
            {
                Tweakeroo.LOGGER.warn("Invalid potion effect name '{}'", name);
            }
        }
    }
}
