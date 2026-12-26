package legend.game.saves;

import legend.core.MathHelper;
import legend.game.inventory.screens.controls.NumberSpinner;

/** Convenience class for simple long-backed configs */
public class LongConfigEntry extends ConfigEntry<Long> {

  public LongConfigEntry(final long defaultValue, final long minValue, final long maxValue, final ConfigStorageLocation storageLocation, final ConfigCategory category, final boolean editable) {
    super(
      defaultValue,
      storageLocation,
      category,
      LongConfigEntry::serialize,
      bytes -> deserialize(bytes, defaultValue, minValue, maxValue)
    );

    if(editable) {
      this.setEditControl((current, gameState) -> {
        final NumberSpinner<Long> spinner = NumberSpinner.longSpinner(current, minValue, maxValue);
        spinner.onChange(val -> gameState.setConfig(this, val));
        return spinner;
      });
    }
  }

  private static byte[] serialize(final long val) {
    final byte[] out = new byte[8];
    MathHelper.set(out, 0, 8, val);
    return out;
  }

  private static long deserialize(final byte[] bytes, final long defaultValue, final long minValue, final long maxValue) {
    if(bytes.length == 8) {
      final long value = MathHelper.get(bytes, 0, 8);
      if(value >= minValue && value <= maxValue) {
        return value;
      }
    }

    return defaultValue;
  }
}
