package pe.soltelematic.mobile.di

import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.annotation.KoinInternalApi
import org.koin.dsl.koinApplication
import pe.soltelematic.mobile.core.push.PushSettingsController
import pe.soltelematic.mobile.core.push.PushTokenRegistration
import pe.soltelematic.mobile.core.session.AlertsCleanup
import pe.soltelematic.mobile.core.session.PushSessionCleanup

/**
 * Cada tipo de la app que pide un constructor está provisto en Koin con ese tipo EXACTO, como tipo
 * principal o con bind/binds (Koin resuelve por el tipo exacto, nunca por la clase que implementa
 * una interfaz). Solo carga los módulos: no crea nada ni necesita Android.
 *
 * Habría detectado el cierre al abrir la app de la Etapa 3: PushSettingsController pedía
 * PushTokenRegistration y PushTokenRegistrar estaba definido sin binds.
 *
 * No usa verify() de koin-test: en Koin 4.0.2 exige declarar a mano cada tipo externo (Context,
 * lambdas, DataStore, File...) y acaba fallando por dentro (NullPointerException) con los tipos
 * genéricos. Aquí solo se miran los tipos de la app (pe.soltelematic.mobile), que son los que Koin
 * tiene que proveer; los externos llegan por androidContext() o se construyen en la definición.
 */
@OptIn(KoinInternalApi::class)
class KoinModulesTest {

    private val definitions by lazy {
        koinApplication {
            modules(networkModule, databaseModule, mapModule, repositoryModule, viewModelModule, debugModule, realtimeModule, pushModule)
        }.koin.instanceRegistry.instances.values.map { it.beanDefinition }.distinct()
    }

    private val providedTypes: Set<Class<*>> by lazy {
        definitions.flatMap { listOf(it.primaryType) + it.secondaryTypes }.map { it.java }.toSet()
    }

    @Test
    fun `cada tipo de la app que pide un constructor esta provisto`() {
        val missing = definitions.flatMap { definition ->
            val constructor = definition.primaryType.java.constructors.maxByOrNull { it.parameterCount }
                ?: return@flatMap emptyList()
            constructor.parameterTypes
                .filter { it.name.startsWith("pe.soltelematic.mobile.") && it !in providedTypes }
                .map { "${definition.primaryType.simpleName} pide ${it.simpleName}" }
        }.distinct()
        assertTrue("Sin definición en Koin:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    @Test
    fun `el registrador del push se resuelve por sus interfaces`() {
        assertTrue(PushTokenRegistration::class.java in providedTypes)
        assertTrue(PushSessionCleanup::class.java in providedTypes)
        assertTrue(AlertsCleanup::class.java in providedTypes)
        assertTrue(PushSettingsController::class.java in providedTypes)
    }
}
