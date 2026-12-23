import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarFile;

/**
 * Checks that every method, field and class used by the game exists in what the
 * app ships or in the Android platform. javac can't see these: JarPatcher adds
 * calls after compilation, and the JDK has methods that Android doesn't. On the
 * phone each one is a NoSuchMethodError the first time the code runs.
 *
 * usage: LinkCheck [checked.jar ...] -- [library.jar ...]
 */
public final class LinkCheck {
  private LinkCheck() { }

  private record Type(String superName, String[] interfaces, Set<String> members) { }
  private record Use(String owner, String member, String from) { }

  private static final Map<String, Type> TYPES = new HashMap<>();
  private static final List<Use> USES = new ArrayList<>();

  public static void main(final String[] args) throws Exception {
    boolean checked = true;
    for(final String arg : args) {
      if("--".equals(arg)) {
        checked = false;
      } else {
        read(arg, checked);
      }
    }

    final Map<String, String> missing = new TreeMap<>();
    final Set<Use> seen = new HashSet<>();
    for(final Use use : USES) {
      if(seen.add(new Use(use.owner, use.member, "")) && !resolves(use.owner, use.member)) {
        missing.put(use.owner + (use.member.isEmpty() ? "" : '.' + use.member), use.from);
      }
    }

    // android.jar lists these with the return type of Buffer; phones have both
    missing.keySet().removeIf(what -> what.matches("(java/nio/\\w+Buffer)\\.\\w+\\(I?\\)L\\1;"));
    // The recompiler's command line, which the game doesn't start
    missing.values().removeIf("org/legendofdragoon/scripting/Shell"::equals);

    missing.forEach((what, from) -> System.out.println(what + "  <- " + from));
    System.out.println("Link check: " + missing.size() + " missing of " + seen.size() + " used");
    if(!missing.isEmpty()) {
      System.exit(1);
    }
  }

  /** An unknown class is reported once as itself, not once per member. */
  private static boolean resolves(final String owner, final String member) {
    final Type type = TYPES.get(owner);
    if(type == null) {
      return !member.isEmpty();
    }
    if(member.isEmpty() || type.members.contains(member)) {
      return true;
    }
    if(type.superName != null && (!TYPES.containsKey(type.superName) || resolves(type.superName, member))) {
      return true;
    }
    for(final String i : type.interfaces) {
      if(!TYPES.containsKey(i) || resolves(i, member)) {
        return true;
      }
    }
    return false;
  }

  private static void read(final String path, final boolean checked) throws Exception {
    try(final JarFile jar = new JarFile(path)) {
      for(final var entry : java.util.Collections.list(jar.entries())) {
        if(!entry.getName().endsWith(".class") || entry.getName().startsWith("META-INF/")) {
          continue;
        }
        try(final InputStream in = jar.getInputStream(entry)) {
          new ClassReader(in.readAllBytes()).accept(new Reader(checked), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
      }
    }
  }

  private static final class Reader extends ClassVisitor {
    private final boolean checked;
    private final Set<String> members = new HashSet<>();
    private String name;

    private Reader(final boolean checked) {
      super(Opcodes.ASM9);
      this.checked = checked;
    }

    private void use(final String owner, final String member) {
      if(this.checked) {
        // Arrays only have the members of Object
        final String type = owner.startsWith("[") ? "java/lang/Object" : owner;
        if(owner.startsWith("[") && member.startsWith("clone(")) {
          return;
        }
        USES.add(new Use(type, "", this.name));
        if(!member.isEmpty()) {
          USES.add(new Use(type, member, this.name));
        }
      }
    }

    @Override
    public void visit(final int version, final int access, final String name, final String signature, final String superName, final String[] interfaces) {
      this.name = name;
      TYPES.putIfAbsent(name, new Type(superName, interfaces == null ? new String[0] : interfaces, this.members));
      if(superName != null) {
        this.use(superName, "");
      }
    }

    @Override
    public FieldVisitor visitField(final int access, final String name, final String descriptor, final String signature, final Object value) {
      this.members.add(name + ':' + descriptor);
      return null;
    }

    @Override
    public MethodVisitor visitMethod(final int access, final String name, final String descriptor, final String signature, final String[] exceptions) {
      this.members.add(name + descriptor);
      return !this.checked ? null : new MethodVisitor(Opcodes.ASM9) {
        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name, final String descriptor, final boolean isInterface) {
          // These are linked by the VM whatever their descriptor
          if(!"java/lang/invoke/VarHandle".equals(owner) && !"java/lang/invoke/MethodHandle".equals(owner)) {
            Reader.this.use(owner, name + descriptor);
          }
        }

        @Override
        public void visitFieldInsn(final int opcode, final String owner, final String name, final String descriptor) {
          Reader.this.use(owner, name + ':' + descriptor);
        }

        @Override
        public void visitTypeInsn(final int opcode, final String type) {
          Reader.this.use(type, "");
        }

        @Override
        public void visitInvokeDynamicInsn(final String name, final String descriptor, final Handle bootstrap, final Object... arguments) {
          for(final Object argument : arguments) {
            if(argument instanceof final Handle handle) {
              Reader.this.use(handle.getOwner(), handle.getName() + (handle.getTag() <= Opcodes.H_PUTSTATIC ? ":" : "") + handle.getDesc());
            }
          }
        }
      };
    }
  }
}
