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

    /// A managed owner for one JVM handle. Use with "using" on a worker thread.
    public sealed class JamesVM : IDisposable
    {
        const string VM="io/james/runtime/JamesVM";
        readonly global::Java.Lang.Object program;
        static global::Java.Lang.Object Wrap(IntPtr local) =>
            global::Java.Lang.Object.GetObject<global::Java.Lang.Object>(local,JniHandleOwnership.TransferLocalRef)
                ?? throw new InvalidOperationException("No game VM object returned.");
        public JamesVM(string module)
        {
            JamesRuntime.RequireVerified();
            IntPtr type=JNIEnv.FindClass(VM);
            IntPtr name=IntPtr.Zero;
            try {
                name=JNIEnv.NewString(module);
                IntPtr method=JNIEnv.GetStaticMethodID(type,"open","(Ljava/lang/String;)Lio/james/runtime/JamesVM;");
                program=Wrap(JNIEnv.CallStaticObjectMethod(type,method,new JValue(name)));
            }
            finally { if(name!=IntPtr.Zero)JNIEnv.DeleteLocalRef(name); JNIEnv.DeleteGlobalRef(type); }
        }
        static long Call(global::Java.Lang.Object target,string rule,long[] args,bool update)
        {
            if(target.Handle==IntPtr.Zero)throw new ObjectDisposedException("JMS");
            if(args.Length>(update?15:16))throw new ArgumentException("Too many game-rule inputs.");
            IntPtr type=JNIEnv.FindClass(update?VM+"$Balance":VM);
            IntPtr name=IntPtr.Zero,values=IntPtr.Zero;
            try {
                name=JNIEnv.NewString(rule);values=JNIEnv.NewArray(args);
                IntPtr method=JNIEnv.GetMethodID(type,update?"apply":"run","(Ljava/lang/String;[J)J");
                return JNIEnv.CallLongMethod(target.Handle,method,new JValue(name),new JValue(values));
            }
            finally {
                if(values!=IntPtr.Zero)JNIEnv.DeleteLocalRef(values);
                if(name!=IntPtr.Zero)JNIEnv.DeleteLocalRef(name);
                JNIEnv.DeleteGlobalRef(type);GC.KeepAlive(target);
            }
        }
        public long Run(string rule,params long[] inputs) => Call(program,rule,inputs,false);
        public Balance Protect(long start,long minimum,long maximum)
        {
            if(program.Handle==IntPtr.Zero)throw new ObjectDisposedException("JMS");
            IntPtr type=JNIEnv.FindClass(VM);
            try {
                IntPtr method=JNIEnv.GetMethodID(type,"protect","(JJJ)Lio/james/runtime/JamesVM$Balance;");
                return new Balance(Wrap(JNIEnv.CallObjectMethod(program.Handle,method,new JValue(start),new JValue(minimum),new JValue(maximum))));
            }
            finally { JNIEnv.DeleteGlobalRef(type);GC.KeepAlive(program); }
        }
        public void Dispose()=>program.Dispose();
        public sealed class Balance : IDisposable
        {
            readonly global::Java.Lang.Object value;
            internal Balance(global::Java.Lang.Object holder){value=holder;}
            public long Apply(string rule,params long[] inputs)=>Call(value,rule,inputs,true);
            public long Read()
            {
                if(value.Handle==IntPtr.Zero)throw new ObjectDisposedException("JMS balance");
                IntPtr type=JNIEnv.FindClass(VM+"$Balance");
                try { return JNIEnv.CallLongMethod(value.Handle,JNIEnv.GetMethodID(type,"read","()J")); }
                finally { JNIEnv.DeleteGlobalRef(type);GC.KeepAlive(value); }
            }
            public void Dispose()
            {
                if(value.Handle==IntPtr.Zero)return;
                IntPtr type=JNIEnv.FindClass(VM+"$Balance");
                try { JNIEnv.CallVoidMethod(value.Handle,JNIEnv.GetMethodID(type,"close","()V")); }
                finally { JNIEnv.DeleteGlobalRef(type);value.Dispose(); }
            }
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
