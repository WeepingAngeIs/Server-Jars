using System;
using System.IO;
using System.ComponentModel;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

namespace Stellar {
    // Use the same open handle for identity checks and the NTFS operation.
    internal static class Storage {
        [StructLayout(LayoutKind.Sequential)]
        struct Info {
            public FileAttributes Attributes;
            public System.Runtime.InteropServices.ComTypes.FILETIME Created, Accessed, Written;
            public uint Volume, High, Low, Links, IdHigh, IdLow;
        }

        [DllImport("kernel32.dll", SetLastError=true)]
        static extern bool GetFileInformationByHandle(SafeFileHandle file, out Info info);

        [DllImport("kernel32.dll", SetLastError=true)]
        static extern bool DeviceIoControl(SafeFileHandle file, uint code, ref ushort input,
            int size, IntPtr output, int length, out int returned, IntPtr overlapped);

        [DllImport("kernel32.dll", SetLastError=true, CharSet=CharSet.Unicode)]
        static extern uint GetCompressedFileSizeW(string path, out uint high);

        internal static long Bytes(string path) {
            uint high;
            uint low = GetCompressedFileSizeW(path, out high);
            if (low == UInt32.MaxValue && Marshal.GetLastWin32Error() != 0)
                throw new Win32Exception();
            return ((long)high << 32) | low;
        }

        internal static string Inspect(FileStream file, out bool compressed) {
            Info info;
            if (!GetFileInformationByHandle(file.SafeFileHandle, out info))
                throw new Win32Exception();
            const FileAttributes blocked = FileAttributes.ReparsePoint | FileAttributes.SparseFile |
                FileAttributes.Offline | FileAttributes.Encrypted | FileAttributes.ReadOnly |
                FileAttributes.System | FileAttributes.Directory;
            if (info.Links != 1 || (info.Attributes & blocked) != 0)
                throw new IOException("Only ordinary, writable, single-link files are supported.");
            compressed = (info.Attributes & FileAttributes.Compressed) != 0;
            return String.Format("{0:X8}-{1:X8}{2:X8}-{3:X8}{4:X8}", info.Volume,
                info.IdHigh, info.IdLow, info.Created.dwHighDateTime, info.Created.dwLowDateTime);
        }

        internal static void Set(FileStream file, bool compress) {
            ushort format = (ushort)(compress ? 1 : 0);
            int returned;
            // FSCTL_SET_COMPRESSION, COMPRESSION_FORMAT_DEFAULT or NONE
            if (!DeviceIoControl(file.SafeFileHandle, 0x9C040, ref format, 2,
                IntPtr.Zero, 0, out returned, IntPtr.Zero)) throw new Win32Exception();
            file.Flush(true);
            bool flag;
            Inspect(file, out flag);
            if (flag != compress) throw new IOException("NTFS did not confirm the requested state.");
        }
    }
}
