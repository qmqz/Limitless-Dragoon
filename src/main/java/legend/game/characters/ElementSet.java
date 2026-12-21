package legend.game.characters;

import legend.core.GameEngine;
import org.legendofdragoon.modloader.registries.RegistryId;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Registry-safe set of {@link Element} instances backed by a {@link LinkedHashSet},
 * allowing arbitrarily many custom/modded elements without 32-bit bitflag collisions.
 */
public class ElementSet implements Iterable<Element> {
  private final Set<Element> elements = new LinkedHashSet<>();

  public ElementSet(final Element... elements) {
    this.addAll(elements);
  }

  public static ElementSet of(final Element... elements) {
    final ElementSet set = new ElementSet();
    if(elements != null) {
      for(final Element element : elements) {
        if(element != null) {
          set.add(element);
        }
      }
    }
    return set;
  }

  public static ElementSet of(@Nullable final Collection<? extends Element> elements) {
    final ElementSet set = new ElementSet();
    if(elements != null) {
      set.addAll(elements);
    }
    return set;
  }

  public static ElementSet copyOf(@Nullable final ElementSet other) {
    final ElementSet set = new ElementSet();
    if(other != null) {
      set.addAll(other);
    }
    return set;
  }

  public static ElementSet fromRegistryIds(@Nullable final Collection<RegistryId> ids) {
    final ElementSet set = new ElementSet();
    if(ids != null) {
      set.setFromRegistryIds(ids);
    }
    return set;
  }

  public static <E extends Enum<E>> ElementSet fromEnumSet(@Nullable final EnumSet<E> enumSet, final Function<? super E, ? extends Element> mapper) {
    Objects.requireNonNull(mapper, "mapper must not be null");
    final ElementSet set = new ElementSet();
    if(enumSet != null) {
      for(final E entry : enumSet) {
        final Element mapped = mapper.apply(entry);
        if(mapped != null) {
          set.add(mapped);
        }
      }
    }
    return set;
  }

  public <E extends Enum<E>> EnumSet<E> toEnumSet(final Class<E> enumType, final Function<? super Element, E> mapper) {
    Objects.requireNonNull(enumType, "enumType must not be null");
    Objects.requireNonNull(mapper, "mapper must not be null");
    final EnumSet<E> result = EnumSet.noneOf(enumType);
    for(final Element element : this.elements) {
      final E mapped = mapper.apply(element);
      if(mapped != null) {
        result.add(mapped);
      }
    }
    return result;
  }

  public ElementSet set(final ElementSet other) {
    return this.clear().addAll(other);
  }

  public ElementSet setFromRegistryIds(final Collection<RegistryId> ids) {
    this.clear();
    if(ids != null) {
      for(final RegistryId id : ids) {
        if(id != null) {
          this.add(Element.fromRegistryId(id).get());
        }
      }
    }
    return this;
  }

  public ElementSet addAll(final ElementSet other) {
    if(other != null) {
      for(final Element element : other) {
        this.add(element);
      }
    }

    return this;
  }

  public ElementSet addAll(final Element... elements) {
    if(elements != null) {
      for(final Element element : elements) {
        this.add(element);
      }
    }

    return this;
  }

  public ElementSet addAll(final Collection<? extends Element> elements) {
    if(elements != null) {
      for(final Element element : elements) {
        if(element != null) {
          this.add(element);
        }
      }
    }

    return this;
  }

  public ElementSet retainAll(final ElementSet other) {
    if(other == null) {
      this.clear();
    } else {
      this.elements.retainAll(other.elements);
    }

    return this;
  }

  public ElementSet removeAll(final ElementSet other) {
    if(other != null) {
      this.elements.removeAll(other.elements);
    }

    return this;
  }

  public ElementSet add(final Element element) {
    this.elements.add(element);
    return this;
  }

  public ElementSet remove(final Element element) {
    this.elements.remove(element);
    return this;
  }

  public ElementSet clear() {
    this.elements.clear();
    return this;
  }

  public boolean contains(final Element element) {
    return this.elements.contains(element);
  }

  public boolean containsAny(@Nullable final ElementSet other) {
    if(other == null || other.isEmpty() || this.isEmpty()) {
      return false;
    }

    for(final Element element : other.elements) {
      if(this.elements.contains(element)) {
        return true;
      }
    }

    return false;
  }

  public boolean containsAll(@Nullable final ElementSet other) {
    return other == null || this.elements.containsAll(other.elements);
  }

  public Set<Element> asUnmodifiableSet() {
    return Collections.unmodifiableSet(this.elements);
  }

  public int size() {
    return this.elements.size();
  }

  public boolean isEmpty() {
    return this.elements.isEmpty();
  }

  /**
   * @deprecated Uses 32-bit element bitflags which collide when mods register custom elements.
   * Use {@link #fromRegistryIds(Collection)} or {@link #setFromRegistryIds(Collection)} instead.
   */
  @Deprecated
  public ElementSet unpack(final int packed) {
    this.clear();

    for(final RegistryId elementId : GameEngine.REGISTRIES.elements) {
      final Element element = GameEngine.REGISTRIES.elements.getEntry(elementId).get();

      if((packed & element.flag) != 0) {
        this.add(element);
      }
    }

    return this;
  }

  /**
   * @deprecated Uses 32-bit element bitflags which collide when mods register custom elements.
   * Store {@link ElementSet} or registry IDs directly instead.
   */
  @Deprecated
  public int pack() {
    int packed = 0;

    for(final Element element : this) {
      packed |= element.flag;
    }

    return packed;
  }

  @Override
  public Iterator<Element> iterator() {
    return this.elements.iterator();
  }

  @Override
  public boolean equals(final Object obj) {
    if(this == obj) {
      return true;
    }
    if(!(obj instanceof final ElementSet other)) {
      return false;
    }
    return this.elements.equals(other.elements);
  }

  @Override
  public int hashCode() {
    return this.elements.hashCode();
  }

  @Override
  public String toString() {
    return this.elements.toString();
  }
}
