plugins { alias(libs.plugins.weft.verify) }
subprojects { pluginManager.apply("run.thespot.weft.verify") }
