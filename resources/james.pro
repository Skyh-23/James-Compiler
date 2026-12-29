-keep class io.james.runtime.JamesProvider { public <init>(); }
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
-keepclassmembers class * extends android.app.Activity { public void *(android.view.View); }
-keepclassmembers class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}
-keepclassmembers enum * { public static **[] values(); public static ** valueOf(java.lang.String); }
-keepattributes Exceptions,InnerClasses,EnclosingMethod,Signature,*Annotation*,LineNumberTable,SourceFile
-renamesourcefileattribute SourceFile
