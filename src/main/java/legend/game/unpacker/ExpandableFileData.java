package legend.game.unpacker;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

public class ExpandableFileData extends FileData {
  private final ExpandableFileData parent;
  private final ExpandableFileData root;
  private int viewSize;

  public ExpandableFileData(final int startSize) {
    super(new byte[startSize]);
    this.parent = null;
    this.root = this;
    this.viewSize = startSize;
  }

  protected ExpandableFileData(final ExpandableFileData parent, final int offset, final int size) {
    super(parent.data, parent.offset + offset, size);
    this.parent = parent;
    this.root = parent.root;
    this.viewSize = size;
  }

  @Override
  public FileData slice(final int offset, final int size) {
    this.checkBounds(offset, size);
    return new ExpandableFileData(this, offset, size);
  }

  @Override
  public int size() {
    return this.viewSize;
  }

  @Override
  public byte[] getBytes() {
    this.data = this.root.data;
    return super.getBytes();
  }

  @Override
  public void write(final OutputStream out) throws IOException {
    out.write(this.root.data, this.offset, this.size());
  }

  @Override
  protected void checkBounds(final int offset, final int size) {
    if(offset < 0) {
      throw new IndexOutOfBoundsException("Negative offset " + offset);
    }

    if(size < 0) {
      throw new IndexOutOfBoundsException("Negative size " + size);
    }

    final long requiredSize = (long)this.offset + offset + size;
    if(requiredSize > Integer.MAX_VALUE) {
      throw new IndexOutOfBoundsException("File end " + requiredSize + " exceeds array limit");
    }

    if(requiredSize > this.root.data.length) {
      long grown = Math.max(1, this.root.data.length);
      while(grown < requiredSize) {
        grown *= 2;
      }
      final int capacity = (int)(grown > Integer.MAX_VALUE ? requiredSize : grown);
      this.root.data = Arrays.copyOf(this.root.data, capacity);
      this.root.viewSize = capacity;
    }

    // Other slices may have grown the backing array since this view was last used.
    this.data = this.root.data;
    for(ExpandableFileData view = this; view != this.root && requiredSize > (long)view.offset + view.viewSize; view = view.parent) {
      view.viewSize = (int)requiredSize - view.offset;
    }
  }
}
