package legend.core.renderer.opengles;

import legend.core.renderer.FrameBuffer;
import legend.core.renderer.FrameBufferAttachment;
import legend.core.renderer.GlCommonBase;

import static legend.core.GameEngine.RENDERER;
import static org.lwjgl.opengles.GLES20.GL_COLOR_ATTACHMENT0;
import static org.lwjgl.opengles.GLES20.GL_DEPTH_ATTACHMENT;
import static org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER;
import static org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER_BINDING;
import static org.lwjgl.opengles.GLES20.GL_FRAMEBUFFER_COMPLETE;
import static org.lwjgl.opengles.GLES20.GL_TEXTURE_2D;
import static org.lwjgl.opengles.GLES20.glBindFramebuffer;
import static org.lwjgl.opengles.GLES20.glCheckFramebufferStatus;
import static org.lwjgl.opengles.GLES20.glDeleteFramebuffers;
import static org.lwjgl.opengles.GLES20.glFramebufferTexture2D;
import static org.lwjgl.opengles.GLES20.glGenFramebuffers;
import static org.lwjgl.opengles.GLES20.glGetInteger;
import static org.lwjgl.opengles.GLES30.glDrawBuffers;
import static org.lwjgl.opengles.GLES32.glObjectLabel;

public class GlesFrameBuffer implements FrameBuffer {
  public final String name;
  private final int id;
  private final boolean hasDepth;

  GlesFrameBuffer(final String name, final FrameBufferAttachment[] attachments) {
    this.name = name;
    final GlesApi api = RENDERER.api() instanceof final GlesApi glesApi ? glesApi : null;
    final int oldFramebuffer = api != null ? api.getActiveFramebuffer() : glGetInteger(GL_FRAMEBUFFER_BINDING);
    final boolean oldHasDepth = api != null && api.isActiveFramebufferHasDepth();

    boolean depthAttached = false;
    for(final FrameBufferAttachment attachment : attachments) {
      if(attachment.type == legend.core.renderer.FrameBufferAttachmentType.DEPTH) {
        depthAttached = true;
        break;
      }
    }
    this.hasDepth = depthAttached;

    this.id = glGenFramebuffers();
    boolean complete = false;
    try {
      this.bind();

      if(RENDERER.api().debugEnabled()) {
        glObjectLabel(GL_FRAMEBUFFER, this.id, name);
      }

      int colourAttachmentIndex = 0;
      for(final FrameBufferAttachment attachment : attachments) {
        final int attachmentType = switch(attachment.type) {
          case COLOUR -> GL_COLOR_ATTACHMENT0 + colourAttachmentIndex++;
          case DEPTH -> GL_DEPTH_ATTACHMENT;
        };

        glFramebufferTexture2D(GL_FRAMEBUFFER, attachmentType, GL_TEXTURE_2D, ((GlesTexture)attachment.texture).id, 0);
      }

      if(colourAttachmentIndex > 1) {
        glDrawBuffers(GlCommonBase.buildDrawBuffers(colourAttachmentIndex, GL_COLOR_ATTACHMENT0));
      }

      final int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
      if(status != GL_FRAMEBUFFER_COMPLETE) {
        throw new RuntimeException("Render buffer " + name + " is not complete! Status: 0x" + Integer.toHexString(status));
      }

      complete = true;
    } finally {
      if(api != null) {
        api.bindFramebuffer(oldFramebuffer, oldHasDepth);
      } else {
        glBindFramebuffer(GL_FRAMEBUFFER, oldFramebuffer);
      }
      if(!complete) {
        glDeleteFramebuffers(this.id);
      }
    }
  }

  @Override
  public void delete() {
    if(RENDERER.api() instanceof final GlesApi api) {
      api.onFramebufferDeleted(this.id);
    }
    glDeleteFramebuffers(this.id);
  }

  @Override
  public void bind() {
    if(RENDERER.api() instanceof final GlesApi api) {
      api.bindFramebuffer(this.id, this.hasDepth);
    } else {
      glBindFramebuffer(GL_FRAMEBUFFER, this.id);
    }
  }

}
