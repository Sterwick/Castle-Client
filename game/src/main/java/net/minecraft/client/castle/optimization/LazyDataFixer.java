package net.minecraft.client.castle.optimization;

import com.mojang.datafixers.DSL;
import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import net.minecraft.util.datafix.DataFixers;

/**
 * The game's data fixer, built the first time something needs upgrading
 * (ADR 0025). Data already at (or past) the version it's being upgraded to comes
 * back untouched, as the real fixer returns it, without building anything;
 * everything else goes to the real fixer.
 */
public final class LazyDataFixer implements DataFixer {

   public static final LazyDataFixer INSTANCE = new LazyDataFixer();

   private LazyDataFixer() {
   }

   @Override
   public <T> Dynamic<T> update(final DSL.TypeReference type, final Dynamic<T> input, final int version, final int newVersion) {
      return version >= newVersion ? input : DataFixers.getDataFixer().update(type, input, version, newVersion);
   }

   @Override
   public Schema getSchema(final int key) {
      return DataFixers.getDataFixer().getSchema(key);
   }
}
