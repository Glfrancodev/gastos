// buildSrc no hereda el settings de la raíz: se le declara el mismo catálogo de versiones.
dependencyResolutionManagement {
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}
