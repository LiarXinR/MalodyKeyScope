// Offline build helper: the Windows Android SDK ships a 32-bit LLVM library.
// Use its C API to emit a position-independent ARM64 ELF object from Clang IR.
using System;
using System.IO;
using System.Runtime.InteropServices;
using P = System.IntPtr;
class EmitObject {
    const string lib = "libLLVM_android.dll";
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeX86Target();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeX86TargetInfo();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeX86TargetMC();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeX86AsmPrinter();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeAArch64Target();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeAArch64TargetInfo();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeAArch64TargetMC();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern void LLVMInitializeAArch64AsmPrinter();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern P LLVMContextCreate();
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern P LLVMCreateMemoryBufferWithMemoryRangeCopy(byte[] b,UIntPtr n,string name);
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern int LLVMParseIRInContext(P c,P b,out P module,out P msg);
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern int LLVMVerifyModule(P m,int mode,out P msg);
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern int LLVMGetTargetFromTriple(string triple,out P target,out P msg);
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern P LLVMCreateTargetMachine(P target,string triple,string cpu,string features,int opt,int reloc,int model);
    [DllImport(lib,CallingConvention=CallingConvention.Cdecl)] static extern int LLVMTargetMachineEmitToFile(P t,P m,string path,int kind,out P msg);
    static void Check(int error, P msg) {
        if(error!=0) throw new Exception(Marshal.PtrToStringAnsi(msg));
    }
    public static int Main(string[] args) {
        try {
            LLVMInitializeAArch64TargetInfo();
            LLVMInitializeAArch64Target();
            LLVMInitializeAArch64TargetMC();
            LLVMInitializeAArch64AsmPrinter();
            bool test=args.Length==3 && args[2]=="fixture";
            if(test) {
                LLVMInitializeX86TargetInfo();
                LLVMInitializeX86Target();
                LLVMInitializeX86TargetMC();
                LLVMInitializeX86AsmPrinter();
            }
            byte[] b=File.ReadAllBytes(args[0]);
            P context=LLVMContextCreate(), module, msg, target;
            P buffer=LLVMCreateMemoryBufferWithMemoryRangeCopy(b,(UIntPtr)b.Length,"scene");
            Check(LLVMParseIRInContext(context,buffer,out module,out msg),msg);
            Check(LLVMVerifyModule(module,2,out msg),msg);
            string triple=test?"x86_64-pc-windows-msvc":"aarch64-linux-android";
            Check(LLVMGetTargetFromTriple(triple,out target,out msg),msg);
            P machine=LLVMCreateTargetMachine(target,triple,"generic","",2,2,0);
            if(machine==P.Zero) throw new Exception("Missing ARM64 backend");
            Check(LLVMTargetMachineEmitToFile(machine,module,args[1],1,out msg),msg);
            return 0;
        } catch(Exception e) {
            Console.Error.WriteLine(e.Message);
            return 1;
        }
    }
}
