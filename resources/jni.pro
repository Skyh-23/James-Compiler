-keep,allowoptimization class io.james.runtime.JamesIntegrity {
    public static boolean isVerified();
    public static boolean hasFailed();
    public static void requireVerified();
}
-keep,allowoptimization class io.james.runtime.JamesAssets {
    public static byte[] read(android.content.Context,java.lang.String);
    public static void unlock(byte[]);
}
-keep,allowoptimization class io.james.runtime.GuardedLong {
    public <init>(long,long,long);
    public long add(long);
    public long get();
}
-keep,allowoptimization class io.james.runtime.JamesState {
    public static byte[] seal(java.lang.String,byte[]);
    public static byte[] open(java.lang.String,byte[]);
}
-keep,allowoptimization class io.james.runtime.JamesVM {
    public static io.james.runtime.JamesVM open(java.lang.String);
    public long run(java.lang.String,long[]);
    public io.james.runtime.JamesVM$Balance protect(long,long,long);
}
-keep,allowoptimization class io.james.runtime.JamesVM$Balance {
    public long read();
    public long apply(java.lang.String,long[]);
    public void close();
}
