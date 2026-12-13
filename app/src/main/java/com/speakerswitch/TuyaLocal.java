package com.speakerswitch;
import java.io.*;import java.net.*;import java.nio.*;import java.nio.charset.StandardCharsets;import java.util.zip.CRC32;import javax.crypto.Cipher;import javax.crypto.spec.SecretKeySpec;import org.json.*;
final class TuyaLocal {
 final String ip,id; final byte[] key; int seq=1;
 TuyaLocal(String ip,String id,String key){this.ip=ip;this.id=id;this.key=key.getBytes(StandardCharsets.UTF_8);if(this.key.length!=16)throw new IllegalArgumentException("Key must be 16 bytes");}
 byte[] crypt(byte[] b,int mode)throws Exception{Cipher c=Cipher.getInstance("AES/ECB/PKCS5Padding");c.init(mode,new SecretKeySpec(key,"AES"));return c.doFinal(b);}
 JSONObject exchange(int cmd,JSONObject json)throws Exception{
 byte[] enc=crypt(json.toString().getBytes(StandardCharsets.UTF_8),Cipher.ENCRYPT_MODE);
 ByteArrayOutputStream payload=new ByteArrayOutputStream();if(cmd==7){payload.write("3.3".getBytes(StandardCharsets.US_ASCII));payload.write(new byte[12]);}payload.write(enc);byte[] p=payload.toByteArray();
 ByteBuffer b=ByteBuffer.allocate(24+p.length);b.putInt(0x55aa).putInt(seq++).putInt(cmd).putInt(p.length+8).put(p);CRC32 crc=new CRC32();crc.update(b.array(),0,b.position());b.putInt((int)crc.getValue()).putInt(0xaa55);
 try(Socket s=new Socket()){s.connect(new InetSocketAddress(ip,6668),3500);s.setSoTimeout(4000);s.getOutputStream().write(b.array());s.getOutputStream().flush();DataInputStream in=new DataInputStream(s.getInputStream());
 for(int i=0;i<4;i++){byte[] header=new byte[16];in.readFully(header);ByteBuffer h=ByteBuffer.wrap(header);if(h.getInt()!=0x55aa)throw new IOException("Unsupported protocol");h.getInt();h.getInt();int n=h.getInt();if(n<12||n>65536)throw new IOException("Invalid response");byte[] r=new byte[n];in.readFully(r);ByteBuffer tail=ByteBuffer.wrap(r);if(tail.getInt(n-4)!=0xaa55)throw new IOException("Invalid frame");CRC32 check=new CRC32();check.update(header);check.update(r,0,n-8);if((int)check.getValue()!=tail.getInt(n-8))throw new IOException("Invalid checksum");if(tail.getInt(0)!=0)throw new IOException("Device rejected request");int start=4,end=n-8;if(end==start)return new JSONObject();if(end-start>=15&&r[start]=='3'&&r[start+1]=='.'&&r[start+2]=='3')start+=15;byte[] data=java.util.Arrays.copyOfRange(r,start,end);String out=new String(crypt(data,Cipher.DECRYPT_MODE),StandardCharsets.UTF_8);return new JSONObject(out);}
 }throw new IOException("No response");}
 JSONObject base()throws Exception{return new JSONObject().put("gwId",id).put("devId",id).put("uid",id).put("t",Long.toString(System.currentTimeMillis()/1000));}
 boolean status()throws Exception{JSONObject r=exchange(10,base());return r.getJSONObject("dps").getBoolean("1");}
 boolean set(boolean on)throws Exception{try{exchange(7,base().put("dps",new JSONObject().put("1",on)));}catch(java.net.SocketTimeoutException ignored){}return status();}
}