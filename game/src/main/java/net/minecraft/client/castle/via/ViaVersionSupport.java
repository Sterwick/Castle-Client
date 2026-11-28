package net.minecraft.client.castle.via;

import io.netty.channel.Channel;
import java.io.File;
import java.lang.reflect.Method;
import net.minecraft.SharedConstants;
import net.minecraft.network.HandlerNames;

/**
 * Background ViaVersion support. It has no mod card or switch: every outgoing
 * connection whose pinged server protocol differs from this client's protocol
 * gets the translation stage installed automatically.
 *
 * <p>The Via classes are loaded reflectively. That keeps Via's large, partly
 * JDK-incompatible dependency graph out of the TeaVM/Wasm-GC link; if the web
 * runtime cannot load it, the connection falls back to the native protocol
 * instead of failing to build or breaking every join.
 */
public final class ViaVersionSupport {

   private static boolean configured;

   private ViaVersionSupport() {
   }

   public static boolean install(final Channel channel, final int serverProtocol) {
      if (channel == null) {
         return false;
      }
      int nativeProtocol = SharedConstants.getCurrentVersion().protocolVersion();
      if (serverProtocol == nativeProtocol) {
         return false;
      }
      try {
         Class<?> via = Class.forName("incari.via.IncariVia");
         Class<?> pipeline = Class.forName("incari.via.ViaPipeline");
         Method supports = via.getMethod("supports", int.class);
         if (!((Boolean) supports.invoke(null, serverProtocol)).booleanValue()) {
            return false;
         }
         synchronized (ViaVersionSupport.class) {
            if (!configured) {
               via.getMethod("configure", File.class, int.class)
                  .invoke(null, new File("via"), nativeProtocol);
               configured = true;
            }
         }
         via.getMethod("load", int.class).invoke(null, serverProtocol);
         pipeline.getMethod("install", Channel.class, int.class, String.class, String.class)
            .invoke(null, channel, serverProtocol, HandlerNames.SPLITTER, HandlerNames.PREPENDER);
         return true;
      } catch (Throwable throwable) {
         // Via needs its mapping data and JDK surface that the browser classlib
         // may not provide. Keep the native connection path rather than failing.
         System.err.println("[Via] unavailable for protocol " + serverProtocol + ": " + throwable);
         return false;
      }
   }
}
