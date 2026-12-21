package legend.game.combat;

import legend.game.characters.Element;
import legend.game.characters.ElementSet;
import legend.game.combat.types.AttackType;

import javax.annotation.Nullable;
import java.util.function.IntSupplier;

/**
 * Pure stateless combat damage, hit/evasion, elemental multiplier, Dragoon Space,
 * and resistance/immunity resolver extracted as a headless-testable foundation for {@link Battle}.
 */
public final class CombatDamageResolver {
  private CombatDamageResolver() { }

  /**
   * Matches {@link Battle#adjustDamageForPower(int, int, int)} integer truncation and float arithmetic.
   */
  public static int adjustDamageForPower(final int damage, final int attackerStat, final int defenderStat) {
    float base = 1.0f;

    if(attackerStat < 0) {
      base /= 2.0f;
    }

    if(defenderStat > 0) {
      base /= 2.0f;
    }

    if(attackerStat > 0) {
      base += 0.5f;
    }

    if(defenderStat < 0) {
      base += 0.5f;
    }

    return (int)(damage * base);
  }

  public static int calculateModifiedAccuracy(final int baseAccuracy, final int tempHitModifier) {
    return baseAccuracy * (tempHitModifier + 100) / 100;
  }

  public static int calculateModifiedAvoid(final int baseAvoid, final int tempAvoidModifier) {
    return baseAvoid * (tempAvoidModifier + 100) / 100;
  }

  /**
   * Determines whether an attack hits given a pre-sampled random roll in {@code [0, 100]}.
   */
  public static boolean doesAttackHit(
    final int baseAccuracy,
    final int tempHitModifier,
    final int baseAvoid,
    final int tempAvoidModifier,
    final int roll0To100,
    final boolean alwaysHit
  ) {
    if(alwaysHit) {
      return true;
    }

    final int effectAccuracy = calculateModifiedAccuracy(baseAccuracy, tempHitModifier);
    final int modifiedAvoidChance = calculateModifiedAvoid(baseAvoid, tempAvoidModifier);
    return modifiedAvoidChance < effectAccuracy && effectAccuracy - modifiedAvoidChance >= roll0To100;
  }

  /**
   * Determines whether an attack hits using a caller-supplied roll generator returning {@code [0, 100]}.
   */
  public static boolean resolveAttackHit(
    final int baseAccuracy,
    final int tempHitModifier,
    final int baseAvoid,
    final int tempAvoidModifier,
    final IntSupplier randomRoll0To100,
    final boolean alwaysHit
  ) {
    if(alwaysHit) {
      return true;
    }

    return doesAttackHit(baseAccuracy, tempHitModifier, baseAvoid, tempAvoidModifier, randomRoll0To100.getAsInt(), false);
  }

  public static int applyElementalInteractions(
    final AttackType attackType,
    final int baseDamage,
    @Nullable final Iterable<Element> attackElements,
    @Nullable final Element defendElement
  ) {
    if(attackElements == null || defendElement == null) {
      return baseDamage;
    }

    int damage = baseDamage;
    for(final Element attackElement : attackElements) {
      if(attackElement == null) {
        continue;
      }

      damage = attackElement.adjustAttackingElementalDamage(attackType, damage, defendElement);
      damage = defendElement.adjustDefendingElementalDamage(attackType, damage, attackElement);
    }

    return damage;
  }

  public static int applyElementalInteractions(
    final AttackType attackType,
    final int baseDamage,
    @Nullable final Element attackElement,
    @Nullable final Element defendElement
  ) {
    if(attackElement == null || defendElement == null) {
      return baseDamage;
    }

    int damage = attackElement.adjustAttackingElementalDamage(attackType, baseDamage, defendElement);
    return defendElement.adjustDefendingElementalDamage(attackType, damage, attackElement);
  }

  /**
   * Applies Dragoon Space damage adjustment using the canonical receiver/argument order:
   * {@code dragoonSpaceElement.adjustDragoonSpaceDamage(attackType, damage, attackElement)}.
   */
  public static int applyDragoonSpace(
    final AttackType attackType,
    final int baseDamage,
    @Nullable final Element dragoonSpaceElement,
    @Nullable final Iterable<Element> attackElements
  ) {
    if(dragoonSpaceElement == null || attackElements == null) {
      return baseDamage;
    }

    int damage = baseDamage;
    for(final Element attackElement : attackElements) {
      if(attackElement == null) {
        continue;
      }

      damage = dragoonSpaceElement.adjustDragoonSpaceDamage(attackType, damage, attackElement);
    }

    return damage;
  }

  public static int applyDragoonSpace(
    final AttackType attackType,
    final int baseDamage,
    @Nullable final Element dragoonSpaceElement,
    @Nullable final Element attackElement
  ) {
    if(dragoonSpaceElement == null || attackElement == null) {
      return baseDamage;
    }

    return dragoonSpaceElement.adjustDragoonSpaceDamage(attackType, baseDamage, attackElement);
  }

  public static int applyResistanceAndImmunity(
    final int damage,
    final AttackType attackType,
    final boolean physicalImmunity,
    final boolean physicalResistance,
    final boolean magicalImmunity,
    final boolean magicalResistance
  ) {
    if(attackType.isPhysical()) {
      if(physicalImmunity) {
        return 0;
      }

      if(physicalResistance) {
        return damage / 2;
      }
    }

    if(attackType.isMagical()) {
      if(magicalImmunity) {
        return 0;
      }

      if(magicalResistance) {
        return damage / 2;
      }
    }

    return damage;
  }

  public static int applyElementalImmunity(
    final int damage,
    @Nullable final Iterable<Element> attackElements,
    @Nullable final ElementSet defenderImmunities
  ) {
    if(attackElements == null || defenderImmunities == null || defenderImmunities.isEmpty()) {
      return damage;
    }

    for(final Element attackElement : attackElements) {
      if(attackElement != null && defenderImmunities.contains(attackElement)) {
        return 0;
      }
    }

    return damage;
  }

  public static int applyElementalImmunity(
    final int damage,
    @Nullable final Element attackElement,
    @Nullable final ElementSet defenderImmunities
  ) {
    if(attackElement == null || defenderImmunities == null || !defenderImmunities.contains(attackElement)) {
      return damage;
    }

    return 0;
  }

  /**
   * Optional combined elemental resistance/immunity helper (immunity returns 0; resistance halves damage).
   */
  public static int applyElementalResistanceAndImmunity(
    final int damage,
    @Nullable final Iterable<Element> attackElements,
    @Nullable final ElementSet defenderResistances,
    @Nullable final ElementSet defenderImmunities
  ) {
    if(attackElements == null) {
      return damage;
    }

    int result = damage;
    for(final Element attackElement : attackElements) {
      if(attackElement == null) {
        continue;
      }

      if(defenderImmunities != null && defenderImmunities.contains(attackElement)) {
        return 0;
      }

      if(defenderResistances != null && defenderResistances.contains(attackElement)) {
        result /= 2;
      }
    }

    return result;
  }

  public static int clampNonNegative(final int damage) {
    return Math.max(0, damage);
  }

  public static int clampMinimum(final int damage, final int minimum) {
    return Math.max(minimum, damage);
  }

  /**
   * Mirrors {@link Battle#calculateMagicDamage}'s non-stat-mod elemental/power/Dragoon-Space core pipeline.
   */
  public static int resolveBaseMagicDamage(
    final int rawDamage,
    final AttackType attackType,
    @Nullable final Element attackElement,
    @Nullable final Element defendElement,
    final int attackerPowerMagicAttack,
    final int defenderPowerMagicDefence,
    @Nullable final Element dragoonSpaceElement
  ) {
    int damage = applyElementalInteractions(attackType, rawDamage, attackElement, defendElement);
    damage = adjustDamageForPower(damage, attackerPowerMagicAttack, defenderPowerMagicDefence);
    damage = applyDragoonSpace(attackType, damage, dragoonSpaceElement, attackElement);
    return clampNonNegative(damage);
  }

  /**
   * Full headless magic damage resolution including magical and elemental resistance/immunity.
   */
  public static int resolveMagicDamage(
    final int rawDamage,
    final AttackType attackType,
    @Nullable final Element attackElement,
    @Nullable final Element defendElement,
    final int attackerPowerMagicAttack,
    final int defenderPowerMagicDefence,
    @Nullable final Element dragoonSpaceElement,
    final boolean magicalImmunity,
    final boolean magicalResistance,
    @Nullable final ElementSet defenderElementalImmunities
  ) {
    int damage = resolveBaseMagicDamage(
      rawDamage,
      attackType,
      attackElement,
      defendElement,
      attackerPowerMagicAttack,
      defenderPowerMagicDefence,
      dragoonSpaceElement
    );
    damage = applyResistanceAndImmunity(damage, attackType, false, false, magicalImmunity, magicalResistance);
    damage = applyElementalImmunity(damage, attackElement, defenderElementalImmunities);
    return clampNonNegative(damage);
  }

  /**
   * Full headless physical damage resolution mirroring {@code CoreMod.PHYSICAL_DAMAGE_FORMULA}.
   */
  public static int resolvePhysicalDamage(
    final int rawDamage,
    @Nullable final Iterable<Element> attackElements,
    @Nullable final Element defendElement,
    final int attackerPowerAttack,
    final int defenderPowerDefence,
    @Nullable final Element dragoonSpaceElement,
    final float multiplier,
    final boolean physicalImmunity,
    final boolean physicalResistance,
    @Nullable final ElementSet defenderElementalImmunities
  ) {
    int damage = applyElementalInteractions(AttackType.PHYSICAL, rawDamage, attackElements, defendElement);
    damage = adjustDamageForPower(damage, attackerPowerAttack, defenderPowerDefence);
    damage = applyDragoonSpace(AttackType.PHYSICAL, damage, dragoonSpaceElement, attackElements);
    damage = clampNonNegative(damage);
    damage = (int)(damage * multiplier);
    damage = clampMinimum(damage, 1);
    damage = applyResistanceAndImmunity(damage, AttackType.PHYSICAL, physicalImmunity, physicalResistance, false, false);
    damage = applyElementalImmunity(damage, attackElements, defenderElementalImmunities);
    return clampNonNegative(damage);
  }
}
