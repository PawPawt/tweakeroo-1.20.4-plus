package fi.dy.masa.tweakeroo.config;

import fi.dy.masa.malilib.config.options.ConfigDouble;

/** MaLiLib 0.18.x uses doubles for decimal sliders. */
public final class ConfigFloat extends ConfigDouble {
    public ConfigFloat(String name, float value, float min, float max, String comment) {
        super(name, value, min, max, comment);
    }
    public float getFloatValue() { return (float) getDoubleValue(); }
}
