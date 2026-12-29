using System;
using System.Buffers.Binary;
using System.Security.Cryptography;
using global::Android.Content;
using global::Android.Runtime;

namespace James.Android
{
    public static class JamesRuntime
    {
        // In .NET for Android JNIEnv.FindClass(string) returns a global reference.
        // NewString, NewArray and CallStaticObjectMethod return local references.
        static bool Status(string name)
        {
            IntPtr type = JNIEnv.FindClass("io/james/runtime/JamesIntegrity");
            try {
                IntPtr method = JNIEnv.GetStaticMethodID(type, name, "()Z");
                return JNIEnv.CallStaticBooleanMethod(type, method);
            }
            finally { JNIEnv.DeleteGlobalRef(type); }
        }
        public static bool IsVerified => Status("isVerified");
        public static bool HasFailed => Status("hasFailed");
        public static void RequireVerified()
        {
            if (!IsVerified) throw new CryptographicException("Package verification pending or failed.");
        }
        public static byte[] ReadAsset(Context context, string name)
        {
            IntPtr type = JNIEnv.FindClass("io/james/runtime/JamesAssets");
            IntPtr path = JNIEnv.NewString(name);
            try {
                IntPtr method = JNIEnv.GetStaticMethodID(type,"read","(Landroid/content/Context;Ljava/lang/String;)[B");
                IntPtr result = JNIEnv.CallStaticObjectMethod(type, method, new JValue(context.Handle), new JValue(path));
                try { return JNIEnv.GetArray<byte>(result) ?? throw new CryptographicException("Missing asset"); }
                finally { JNIEnv.DeleteLocalRef(result); }
            }
            finally { JNIEnv.DeleteLocalRef(path); JNIEnv.DeleteGlobalRef(type); }
        }
        public static void Unlock(byte[] key)
        {
            if (key.Length != 32) throw new ArgumentException("Expected a 32-byte content key.");
            IntPtr type = JNIEnv.FindClass("io/james/runtime/JamesAssets");
            IntPtr bytes = JNIEnv.NewArray(key);
            try {
                IntPtr method = JNIEnv.GetStaticMethodID(type,"unlock","([B)V");
                JNIEnv.CallStaticVoidMethod(type, method, new JValue(bytes));
            }
            finally { JNIEnv.DeleteLocalRef(bytes); JNIEnv.DeleteGlobalRef(type); }
        }
    }

    public sealed class GuardedLong
    {
        readonly object gate = new();
        readonly byte[] key = RandomNumberGenerator.GetBytes(32);
        readonly long min, max;
        long current, revision;
        byte[] tag;
        bool invalid;
        public GuardedLong(long initial, long low, long high)
        {
            if (initial<low || initial>high) throw new ArgumentOutOfRangeException(nameof(initial));
            current=initial; min=low; max=high; tag=Authenticate();
        }
        private byte[] Authenticate()
        {
            Span<byte> data=stackalloc byte[32];
            BinaryPrimitives.WriteInt64LittleEndian(data,current);
            BinaryPrimitives.WriteInt64LittleEndian(data[8..],revision);
            BinaryPrimitives.WriteInt64LittleEndian(data[16..],min);
            BinaryPrimitives.WriteInt64LittleEndian(data[24..],max);
            return HMACSHA256.HashData(key,data);
        }
        private void Verify()
        {
            if (invalid || current<min || current>max || !CryptographicOperations.FixedTimeEquals(tag,Authenticate())) {
                invalid=true;
                throw new CryptographicException("Guarded value failed authentication.");
            }
        }
        public long Value { get { lock(gate) { Verify(); return current; } } }
        public long Add(long delta)
        {
            lock(gate) {
                Verify();
                long next=checked(current+delta);
                if (next<min || next>max) throw new ArgumentOutOfRangeException(nameof(delta));
                revision=checked(revision+1); current=next; tag=Authenticate(); return current;
            }
        }
    }
}
