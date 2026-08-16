# Kotlin metadata / Compose are handled by the AGP defaults.
# Keep enum names: several UI labels are derived from enum constants.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
