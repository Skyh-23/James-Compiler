package james;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Build the Windows icon from the same vector mark as the desktop sidebar. */
public class IconWriter {
    public static void main(String[] args)throws Exception{
        int[] sizes={16,24,32,48,64,128,256};
        int offset=6+16*sizes.length;
        ByteBuffer header=ByteBuffer.allocate(offset).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short)0).putShort((short)1).putShort((short)sizes.length);
        List<byte[]> images=new ArrayList<>();
        for(int size:sizes){
            ByteArrayOutputStream b=new ByteArrayOutputStream();
            ImageIO.write(Design.logo(size),"png",b);
            header.put((byte)size).put((byte)size).putShort((short)0).putShort((short)1).putShort((short)32).putInt(b.size()).putInt(offset);
            images.add(b.toByteArray());offset+=b.size();
        }
        try(OutputStream os=Files.newOutputStream(Path.of(args[0]))){os.write(header.array());for(byte[] img:images)os.write(img);}
    }
}
