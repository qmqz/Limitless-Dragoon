package legend.game.android;

import java.util.AbstractList;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.RandomAccess;
import java.util.stream.IntStream;

/** Primitive operations used by shared game code that the JDK does not supply. */
public final class AndroidCollections {
  private AndroidCollections() { }

  // Keep List interoperability for party edits, with primitive access in hot loops.
  public static final class IntList extends AbstractList<Integer> implements RandomAccess {
    private int[] values = new int[4];
    private int size;

    @Override public int size() { return this.size; }
    @Override public Integer get(final int index) { return this.getInt(index); }
    @Override public Integer set(final int index, final Integer value) {
      final int old = this.getInt(index);
      this.values[index] = value;
      return old;
    }

    public int getInt(final int index) {
      if(index < 0 || index >= this.size) throw new IndexOutOfBoundsException();
      return this.values[index];
    }

    public boolean contains(final int value) {
      for(int i = 0; i < this.size; i++) {
        if(this.values[i] == value) return true;
      }
      return false;
    }

    private void grow() {
      if(this.size == this.values.length) this.values = Arrays.copyOf(this.values, this.size * 2);
      this.modCount++;
    }

    // V8/V9 saves encode signed party indices as shorts.
    public boolean add(final int value) {
      this.grow();
      this.values[this.size++] = value;
      return true;
    }

    @Override public boolean add(final Integer value) { return this.add(value.intValue()); }
    @Override public void add(final int index, final Integer value) {
      if(index < 0 || index > this.size) throw new IndexOutOfBoundsException();
      final int element = value;
      this.grow();
      System.arraycopy(this.values, index, this.values, index + 1, this.size - index);
      this.values[index] = element;
      this.size++;
    }

    @Override public Integer remove(final int index) { return this.removeInt(index); }
    public int removeInt(final int index) {
      final int old = this.getInt(index);
      this.removeRange(index, index + 1);
      return old;
    }

    @Override protected void removeRange(final int from, final int to) {
      if(from < 0 || to < from || to > this.size) throw new IndexOutOfBoundsException();
      System.arraycopy(this.values, to, this.values, from, this.size - to);
      this.size -= to - from;
      this.modCount++;
    }

    public void removeElements(final int from, final int to) { this.removeRange(from, to); }
    public IntStream intStream() { return Arrays.stream(this.values, 0, this.size); }
  }

  /** Encounters have one to three distinct IDs. A fourth triggers the engine's validation. */
  public static final class MonsterIds extends AbstractSet<Integer> {
    private final int[] ids = new int[4];
    private int size;

    public boolean add(final int id) {
      for(int i = 0; i < this.size; i++) if(this.ids[i] == id) return false;
      if(this.size == this.ids.length) throw new IllegalArgumentException("There cannot be more than 3 unique monsters in an encounter");
      this.ids[this.size++] = id;
      return true;
    }

    @Override public boolean add(final Integer id) { return this.add(id.intValue()); }
    @Override public int size() { return this.size; }
    @Override public Iterator<Integer> iterator() {
      return new Iterator<>() {
        private int next;
        public boolean hasNext() { return this.next < size; }
        public Integer next() {
          if(!this.hasNext()) throw new NoSuchElementException();
          return ids[this.next++];
        }
      };
    }
  }

  /** Reused every animation frame. Avoid allocating a boxed Float for each depth. */
  public static final class Depths {
    private float[] values = new float[16];
    private int size;

    public void add(final float value) {
      if(this.size == this.values.length) this.values = Arrays.copyOf(this.values, this.size * 2);
      this.values[this.size++] = value;
    }

    public float getFloat(final int index) {
      if(index < 0 || index >= this.size) throw new IndexOutOfBoundsException();
      return this.values[index];
    }

    public int size() { return this.size; }
    public void clear() { this.size = 0; }
  }

  public record Pan(float leftFloat, float rightFloat) { }

  @FunctionalInterface
  public interface DistanceModifier {
    float get(float distance);
  }
}
