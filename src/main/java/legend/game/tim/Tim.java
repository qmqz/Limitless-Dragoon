package legend.game.tim;

import legend.core.gpu.Bpp;
import legend.core.gpu.Rect4i;
import legend.game.unpacker.FileData;

import static legend.core.GameEngine.GPU;

public class Tim {
  public static final int MAGIC = 0x10;
  public static final int PXL_MAGIC = 0x11;
  public static final int CLT_MAGIC = 0x12;
  private static final int MIN_HEADER_SIZE = 0x14;
  private static final int BLOCK_HEADER_SIZE = 0x0c;

  private final FileData data;

  public Tim(final FileData data) {
    if(data == null) {
      throw new IllegalArgumentException("TIM data must not be null");
    }

    if(data.size() < MIN_HEADER_SIZE) {
      throw new IllegalArgumentException("TIM header too small: " + data.size() + " bytes (minimum " + MIN_HEADER_SIZE + ')');
    }

    final int magic = data.readInt(0x0);
    if(!isValidMagic(magic)) {
      throw new IllegalArgumentException("Invalid TIM/PXL/CLT magic: 0x%08x (expected 0x%08x, 0x%08x, or 0x%08x)".formatted(magic, MAGIC, PXL_MAGIC, CLT_MAGIC));
    }

    this.data = data;
  }

  public static boolean isValidMagic(final int magic) {
    return magic == MAGIC || magic == PXL_MAGIC || magic == CLT_MAGIC;
  }

  public static boolean hasValidHeader(final FileData data) {
    return data != null && data.size() >= MIN_HEADER_SIZE && isValidMagic(data.readInt(0x0));
  }

  public FileData getData() {
    return this.data;
  }

  public int getImageDataOffset() {
    if(this.hasClut()) {
      final int clutBlockSize = this.data.readInt(0x8);
      if(clutBlockSize < BLOCK_HEADER_SIZE || clutBlockSize > this.data.size() - MIN_HEADER_SIZE) {
        throw new IllegalStateException("Invalid TIM CLUT block size: " + clutBlockSize + " (total=" + this.data.size() + ')');
      }

      return clutBlockSize;
    }

    return 0;
  }

  public int getFlags() {
    return this.data.readInt(0x4);
  }

  public Bpp getBpp() {
    return Bpp.of(this.getFlags() & 0b111);
  }

  public boolean hasClut() {
    return (this.getFlags() & 0b1000) != 0;
  }

  public Rect4i getClutRect() {
    if(!this.hasClut()) {
      throw new IllegalStateException("TIM has no CLUT");
    }

    return this.data.readRect(0xc, new Rect4i());
  }

  public int getClutOffset() {
    if(!this.hasClut()) {
      throw new IllegalStateException("TIM has no CLUT");
    }

    return 0x14;
  }

  public FileData getClutData() {
    final int offset = this.getClutOffset();
    final int clutBlockSize = this.data.readInt(0x8);
    if(clutBlockSize < BLOCK_HEADER_SIZE || clutBlockSize > this.data.size() - 0x8) {
      throw new IllegalStateException("Invalid TIM CLUT block size: " + clutBlockSize + " (total=" + this.data.size() + ')');
    }

    return this.data.slice(offset, clutBlockSize - BLOCK_HEADER_SIZE);
  }

  public Rect4i getImageRect() {
    return this.data.readRect(this.getImageDataOffset() + 0xc, new Rect4i());
  }

  public int getImageOffset() {
    return this.getImageDataOffset() + 0x14;
  }

  public FileData getImageData() {
    final int imageDataOffset = this.getImageDataOffset();
    final int imageBlockSize = this.data.readInt(imageDataOffset + 0x8);
    if(imageBlockSize < BLOCK_HEADER_SIZE || imageBlockSize > this.data.size() - (imageDataOffset + 0x8)) {
      throw new IllegalStateException("Invalid TIM image block size: " + imageBlockSize + " at offset " + imageDataOffset + " (total=" + this.data.size() + ')');
    }

    return this.data.slice(imageDataOffset + 0x14, imageBlockSize - BLOCK_HEADER_SIZE);
  }

  public void uploadToGpu() {
    GPU.uploadData15(this.getImageRect(), this.getImageData());

    if(this.hasClut()) {
      GPU.uploadData15(this.getClutRect(), this.getClutData());
    }
  }
}
