package legend.game.characters;

public class VitalsStat extends FractionalStat {
  private java.util.function.BooleanSupplier unlimited;

  /** Only the player's temporary battle copy is bound. Never copy this into a save or a monster. */
  public void bindUnlimited(final java.util.function.BooleanSupplier enabled) {
    this.unlimited = enabled;
  }

  @Override
  public int getCurrent() {
    return this.unlimited != null && this.unlimited.getAsBoolean() ? this.getMax() : super.getCurrent();
  }

  @Override
  public void setCurrent(final int value) {
    if(this.unlimited == null || !this.unlimited.getAsBoolean()) {
      super.setCurrent(value);
    }
  }

  public VitalsStat(final StatType<VitalsStat> type, final StatCollection stats) {
    super(type, stats, value -> Math.max(0, value));
  }

  @Override
  public VitalsStat copy(final StatCollection stats) {
    final VitalsStat stat = new VitalsStat((StatType<VitalsStat>)this.type, stats);
    stat.set(this);
    return stat;
  }
}
