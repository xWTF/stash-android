-keepattributes *Annotation*,InnerClasses,Signature,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve Kotlinx Serialization metadata & generated serializers on @Serializable DTOs and Type-Safe Routes
-keep @kotlinx.serialization.Serializable class wtf.x.android.stash.**
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

# Preserve Navigation Compose type-safe route classes inspected via KClass
-keep class wtf.x.android.stash.ui.navigation.StashRoute$* { *; }
