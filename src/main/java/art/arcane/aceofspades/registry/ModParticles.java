package art.arcane.aceofspades.registry;

import art.arcane.aceofspades.AceOfSpades;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Effect particles. All are spawned client-side only. The tracer passes its end point through the
 * velocity arguments.
 */
public final class ModParticles {
  private static final DeferredRegister<ParticleType<?>> PARTICLES =
      DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, AceOfSpades.MOD_ID);

  public static final RegistryObject<SimpleParticleType> SPARK = simple("spark");
  public static final RegistryObject<SimpleParticleType> EMBER = simple("ember");
  public static final RegistryObject<SimpleParticleType> SMOKE = simple("smoke");
  public static final RegistryObject<SimpleParticleType> FLASH = simple("flash");
  public static final RegistryObject<SimpleParticleType> TRACER = simple("tracer");

  private ModParticles() {}

  public static void register(IEventBus bus) {
    PARTICLES.register(bus);
  }

  private static RegistryObject<SimpleParticleType> simple(String name) {
    return PARTICLES.register(name, () -> new SimpleParticleType(true));
  }
}
