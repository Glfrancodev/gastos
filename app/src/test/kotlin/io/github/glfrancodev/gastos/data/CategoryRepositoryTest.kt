package io.github.glfrancodev.gastos.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryRepositoryTest {
    private lateinit var database: GastosDatabase
    private lateinit var repository: CategoryRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = GastosDatabase.inMemoryBuilder(context).allowMainThreadQueries().build()
        repository = CategoryRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun seedsAllLiteralD12CategoriesEnabledAndOrdered() = runBlocking {
        val all = repository.observeAll().first()
        val enabled = repository.getEnabled()

        assertThat(all).isEqualTo(EXPECTED_D12_CATEGORIES)
        assertThat(enabled).isEqualTo(EXPECTED_D12_CATEGORIES)
    }

    @Test
    fun disablesAndReenablesCategoryWithoutDeletingIt() = runBlocking {
        assertThat(repository.setEnabled("ropa", false)).isTrue()

        val allAfterDisable = repository.observeAll().first()
        val enabledAfterDisable = repository.getEnabled()

        assertThat(allAfterDisable.size).isEqualTo(EXPECTED_D12_CATEGORIES.size)
        assertThat(allAfterDisable.first { it.id == "ropa" }.enabled).isFalse()
        assertThat(enabledAfterDisable.map { it.id }).doesNotContain("ropa")
        assertThat(enabledAfterDisable.size).isEqualTo(EXPECTED_D12_CATEGORIES.size - 1)

        assertThat(repository.setEnabled("ropa", true)).isTrue()
        assertThat(repository.getEnabled()).isEqualTo(EXPECTED_D12_CATEGORIES)
    }

    @Test
    fun refusesToDisableOtherInBothDaoAndRepository() = runBlocking {
        // Guarda directa en el DAO SQL.
        assertThat(database.categoryDao().updateEnabled(Category.OTHER_ID, false)).isEqualTo(0)
        // Guarda en el repositorio.
        assertThat(repository.setEnabled(Category.OTHER_ID, false)).isFalse()

        val other = repository.observeAll().first().first { it.id == Category.OTHER_ID }
        assertThat(other.enabled).isTrue()
        assertThat(other.isFixed).isTrue()
        assertThat(repository.getEnabled().any { it.id == Category.OTHER_ID }).isTrue()

        // Habilitar explícitamente "Otros" sigue devolviendo true.
        assertThat(repository.setEnabled(Category.OTHER_ID, true)).isTrue()
    }

    @Test
    fun returnsFalseForUnknownCategoryId() = runBlocking {
        assertThat(repository.setEnabled("inexistente", false)).isFalse()
    }

    companion object {
        private val EXPECTED_D12_CATEGORIES =
            listOf(
                Category(id = "mercado_comida", name = "Mercado/comida", enabled = true, sortOrder = 0),
                Category(id = "casa", name = "Casa", enabled = true, sortOrder = 1),
                Category(id = "transporte", name = "Transporte", enabled = true, sortOrder = 2),
                Category(id = "salud", name = "Salud", enabled = true, sortOrder = 3),
                Category(id = "servicios", name = "Servicios (luz, agua, internet)", enabled = true, sortOrder = 4),
                Category(id = "ropa", name = "Ropa", enabled = true, sortOrder = 5),
                Category(id = "otros", name = "Otros", enabled = true, sortOrder = 6)
            )
    }
}
