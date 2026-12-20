package io.github.glfrancodev.gastos.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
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
    fun seedsAllDefaultCategoriesEnabledAndOrdered() = runBlocking {
        val all = repository.getAll()
        val enabled = repository.getEnabled()

        assertThat(all).isEqualTo(DefaultCategories.ALL)
        assertThat(enabled).isEqualTo(DefaultCategories.ALL)
        assertThat(all.map { it.name }).containsExactly(
            "Mercado/comida",
            "Casa",
            "Transporte",
            "Salud",
            "Servicios (luz, agua, internet)",
            "Ropa",
            "Otros"
        )
    }

    @Test
    fun disablesAndReenablesCategoryWithoutDeletingIt() = runBlocking {
        assertThat(repository.setEnabled("ropa", false)).isTrue()

        val allAfterDisable = repository.observeAll().first()
        val enabledAfterDisable = repository.observeEnabled().first()

        assertThat(allAfterDisable.size).isEqualTo(DefaultCategories.ALL.size)
        assertThat(repository.get("ropa")?.enabled).isEqualTo(false)
        assertThat(enabledAfterDisable.map { it.id }).doesNotContain("ropa")
        assertThat(enabledAfterDisable.size).isEqualTo(DefaultCategories.ALL.size - 1)

        assertThat(repository.setEnabled("ropa", true)).isTrue()
        assertThat(repository.getEnabled()).isEqualTo(DefaultCategories.ALL)
    }

    @Test
    fun refusesToDisableOtherFallbackCategory() = runBlocking {
        assertThat(repository.setEnabled(Category.OTHER_ID, false)).isFalse()

        val other = repository.get(Category.OTHER_ID)
        assertThat(other?.enabled).isEqualTo(true)
        assertThat(other?.isFixed).isEqualTo(true)
        assertThat(repository.getEnabled().any { it.id == Category.OTHER_ID }).isTrue()

        // Habilitar explícitamente "Otros" sigue devolviendo true.
        assertThat(repository.setEnabled(Category.OTHER_ID, true)).isTrue()
    }

    @Test
    fun returnsFalseAndNullForUnknownCategoryId() = runBlocking {
        assertThat(repository.get("inexistente")).isNull()
        assertThat(repository.setEnabled("inexistente", false)).isFalse()
    }
}
