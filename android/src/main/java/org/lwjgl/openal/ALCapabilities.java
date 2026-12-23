package org.lwjgl.openal;

/** Mirrors LWJGL's ALCapabilities for the Android backend. */
public final class ALCapabilities {
  public final boolean OpenAL10 = true;
  /** AL10 plays everything as 16-bit PCM, so let the sequencer produce that directly. */
  public final boolean AL_EXT_FLOAT32 = false;
}
