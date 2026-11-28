package net.minecraft.client.castle.via;

import incari.via.IncariVia;
import incari.via.ViaPipeline;
import io.netty.channel.Channel;
import java.io.File;
import net.minecraft.SharedConstants;
import net.minecraft.network.HandlerNames;

/**
 * Background ViaVersion support. It has no mod card or switch: every outgoing
 * connection whose pinged server protocol differs from this client's protocol
 * gets the translation stage installed automatically.
 *
 * <p>Called from the server-connector thread, never the render thread. Via loads
 * its mapping data on first use, which is why this must stay off the main thread.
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
      if (serverProtocol == nativeProtocol || !IncariVia.supports(serverProtocol)) {
         return false;
      }
      synchronized (ViaVersionSupport.class) {
         if (!configured) {
            IncariVia.configure(new File("via"), nativeProtocol);
            configured = true;
         }
      }
      try {
         IncariVia.load(serverProtocol);
         ViaPipeline.install(channel, serverProtocol, HandlerNames.SPLITTER, HandlerNames.PREPENDER);
         return true;
      } catch (Throwable throwable) {
         // Via needs its mapping data from the class path. If a browser build was
         // packaged without it, keep the native connection path instead of
         // failing every join. The card still reports Via as enabled.
         System.err.println("[Via] could not install for protocol " + serverProtocol + ": " + throwable);
         return false;
      }
   }
}
