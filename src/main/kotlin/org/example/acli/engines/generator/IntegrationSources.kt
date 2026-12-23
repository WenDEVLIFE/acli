package org.example.acli.engines.generator

/** Deterministic Kotlin source templates used by `acli generate integration`. */
internal object IntegrationSources {

    fun roomDatabase(packageName: String): String =
        """
        package $packageName.data.local

        import androidx.room.Dao
        import androidx.room.Database
        import androidx.room.Entity
        import androidx.room.Insert
        import androidx.room.PrimaryKey
        import androidx.room.Query
        import androidx.room.RoomDatabase

        @Entity(tableName = "example_items")
        data class ExampleItem(
            @PrimaryKey(autoGenerate = true)
            val id: Long = 0,
            val name: String,
        )

        @Dao
        interface ExampleItemDao {
            @Insert
            suspend fun insert(item: ExampleItem)

            @Query("SELECT * FROM example_items ORDER BY id")
            suspend fun findAll(): List<ExampleItem>
        }

        @Database(entities = [ExampleItem::class], version = 1, exportSchema = false)
        abstract class AppDatabase : RoomDatabase() {
            abstract fun exampleItemDao(): ExampleItemDao
        }
        """.trimIndent() + "\n"

    fun dataStorePreferences(packageName: String): String =
        """
        package $packageName.data.local

        import android.content.Context
        import androidx.datastore.core.DataStore
        import androidx.datastore.preferences.core.Preferences
        import androidx.datastore.preferences.core.booleanPreferencesKey
        import androidx.datastore.preferences.core.edit
        import androidx.datastore.preferences.core.emptyPreferences
        import androidx.datastore.preferences.preferencesDataStore
        import kotlinx.coroutines.flow.Flow
        import kotlinx.coroutines.flow.catch
        import kotlinx.coroutines.flow.map
        import java.io.IOException

        private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "user_preferences")

        class UserPreferences(private val context: Context) {
            private object Keys {
                val darkMode = booleanPreferencesKey("dark_mode")
            }

            val darkMode: Flow<Boolean> = context.dataStore.data
                .catch { exception ->
                    if (exception is IOException) {
                        emit(emptyPreferences())
                    } else {
                        throw exception
                    }
                }
                .map { preferences -> preferences[Keys.darkMode] ?: false }

            suspend fun setDarkMode(enabled: Boolean) {
                context.dataStore.edit { preferences ->
                    preferences[Keys.darkMode] = enabled
                }
            }
        }
        """.trimIndent() + "\n"

    fun retrofitClient(packageName: String): String =
        """
        package $packageName.data.remote

        import retrofit2.Retrofit
        import retrofit2.converter.gson.GsonConverterFactory
        import retrofit2.http.GET

        interface ExampleApi {
            @GET("items")
            suspend fun getItems(): List<String>
        }

        object ApiClient {
            private const val BASE_URL = "https://example.com/"

            val api: ExampleApi by lazy {
                Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                    .create(ExampleApi::class.java)
            }
        }
        """.trimIndent() + "\n"

    fun ktorClient(packageName: String): String =
        """
        package $packageName.data.remote

        import io.ktor.client.HttpClient
        import io.ktor.client.engine.okhttp.OkHttp
        import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
        import io.ktor.serialization.kotlinx.json.json
        import kotlinx.serialization.json.Json

        object HttpClientFactory {
            fun create(): HttpClient = HttpClient(OkHttp) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
            }
        }
        """.trimIndent() + "\n"

    fun hiltApplication(packageName: String): String =
        """
        package $packageName

        import android.app.Application
        import dagger.hilt.android.HiltAndroidApp

        @HiltAndroidApp
        class AppApplication : Application()
        """.trimIndent() + "\n"

    fun koinModule(packageName: String): String =
        """
        package $packageName.di

        import org.koin.dsl.module

        val appModule = module {
            // Declare bindings here, for example:
            // single { ExampleRepository(get()) }
        }
        """.trimIndent() + "\n"
}
