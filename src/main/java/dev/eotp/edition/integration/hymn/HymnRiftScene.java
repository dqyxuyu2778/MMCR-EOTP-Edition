package dev.eotp.edition.integration.hymn;

import dev.eotp.core.EOTPCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import java.io.*;
import java.nio.ByteBuffer;
import static org.lwjgl.opengl.GL33C.*;

/** Renders a detached destination scene to a depth-tested texture shared by all gates to that destination. */
final class HymnRiftScene extends AbstractTexture {
    static final ResourceLocation AURORIAN=EOTPCore.id("dynamic/aurorian_rift"), TWILIGHT=EOTPCore.id("dynamic/twilight_rift");
    static final int[] COLORS=Passage.AURORA;
    private static final int W=576,H=384;
    private record CameraPath(Vector3f start, Vector3f end, Vector3f aim) {}
    private final CameraPath[] cameras=new CameraPath[6];
    private final RiftPonderLevel.Baker[] pending=new RiftPonderLevel.Baker[6];
    private final int[] vertices=new int[6], vaos=new int[6], counts=new int[6];
    private final ResourceManager resources;
    private int indexCapacity;
    private static HymnRiftScene aurorian, twilight;
    private final boolean forest;
    private final String vs,fs;
    private int program,fb,depth,indices;
    private float last=Float.NaN;

    static void reload(ResourceManager rm) throws IOException {
        aurorian=new HymnRiftScene(rm,false);
        twilight=new HymnRiftScene(rm,true);
        var textures=Minecraft.getInstance().getTextureManager();
        textures.register(AURORIAN,aurorian);
        textures.register(TWILIGHT,twilight);
    }
    private HymnRiftScene(ResourceManager rm,boolean forest)throws IOException{
        this.forest=forest;this.resources=rm;
        String scene=forest?"twilight":"aurorian";
        try(var a=rm.open(EOTPCore.id("hymn/aurorian.vert"));var b=rm.open(EOTPCore.id("hymn/"+scene+".frag"))){
            vs=new String(a.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);fs=new String(b.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        }
    }
    static void discardPending() {
        if(aurorian!=null)java.util.Arrays.fill(aurorian.pending,null);
        if(twilight!=null)java.util.Arrays.fill(twilight.pending,null);
    }
    private void prepareShot(int i,long deadline) {
        if(vaos[i]!=0)return;
        if(pending[i]==null) {
            var id=EOTPCore.id("hymn/scenes/"+(forest?"twilight":"aurorian")+"_"+i+".vox.gz");
            try {
                var sample=RiftPonderLevel.read(resources,id);
                cameras[i]=new CameraPath(sample.start(),sample.end(),sample.aim());
                pending[i]=new RiftPonderLevel.Baker(sample,Minecraft.getInstance().level);
            }
            catch(IOException e){throw new UncheckedIOException("Loading "+id,e);}
        }
        if(!pending[i].advance(deadline))return;
        ByteBuffer data=pending[i].finish();
        pending[i]=null;
        int count=data.remaining()/64;
        vaos[i]=glGenVertexArrays();glBindVertexArray(vaos[i]);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,indices);
        if(count>indexCapacity) {
            var elements=BufferUtils.createIntBuffer(count*6);
            for(int j=0;j<count;j++){int v=j*4;elements.put(v).put(v+1).put(v+2).put(v).put(v+2).put(v+3);}
            glBufferData(GL_ELEMENT_ARRAY_BUFFER,elements.flip(),GL_STATIC_DRAW);
            indexCapacity=count;
        }
        vertices[i]=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,vertices[i]);glBufferData(GL_ARRAY_BUFFER,data,GL_STATIC_DRAW);
        glVertexAttribPointer(0,3,GL_SHORT,false,16,0L);glVertexAttribPointer(1,2,GL_FLOAT,false,16,8L);
        glVertexAttribPointer(2,2,GL_UNSIGNED_BYTE,false,16,6L);
        for(int j=0;j<3;j++)glEnableVertexAttribArray(j);
        counts[i]=count;
    }
    @Override public void load(ResourceManager rm){}
    private static int compile(int type,String src){
        int id=glCreateShader(type);glShaderSource(id,src);glCompileShader(id);
        if(glGetShaderi(id,GL_COMPILE_STATUS)==0)throw new IllegalStateException(glGetShaderInfoLog(id));return id;
    }
    private static void texture(int tex,int w,int h,ByteBuffer pixels,int filter){
        glBindTexture(GL_TEXTURE_2D,tex);
        for(int key:new int[]{GL_TEXTURE_MIN_FILTER,GL_TEXTURE_MAG_FILTER})glTexParameteri(GL_TEXTURE_2D,key,filter);
        for(int key:new int[]{GL_TEXTURE_WRAP_S,GL_TEXTURE_WRAP_T})glTexParameteri(GL_TEXTURE_2D,key,GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
    }
    private void init(){
        program=glCreateProgram();
        for(int s:new int[]{compile(GL_VERTEX_SHADER,vs),compile(GL_FRAGMENT_SHADER,fs)}){glAttachShader(program,s);glDeleteShader(s);}
        glBindAttribLocation(program,0,"Position");glBindAttribLocation(program,1,"UV");glBindAttribLocation(program,2,"Material");
        glLinkProgram(program);if(glGetProgrami(program,GL_LINK_STATUS)==0)throw new IllegalStateException(glGetProgramInfoLog(program));
        indices=glGenBuffers();
        fb=glGenFramebuffers();glBindFramebuffer(GL_FRAMEBUFFER,fb);texture(getId(),W,H,null,GL_LINEAR);
        glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,getId(),0);
        depth=glGenRenderbuffers();glBindRenderbuffer(GL_RENDERBUFFER,depth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,W,H);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,depth);
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Incomplete Aurorian rift target");
    }
    private void uniform(String name,Vector3f v){glUniform3f(glGetUniformLocation(program,name),v.x,v.y,v.z);}
    static void update(boolean forest,int shot,float progress,float tick,float flash){var current=forest?twilight:aurorian;if(current!=null&&current.last!=tick){current.draw(shot,progress,tick,flash);current.last=tick;}}
    private void draw(int shot,float progress,float tick,float flash){
        int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING),draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),pr=glGetInteger(GL_CURRENT_PROGRAM),vao=glGetInteger(GL_VERTEX_ARRAY_BINDING);
        int ab=glGetInteger(GL_ARRAY_BUFFER_BINDING),rb=glGetInteger(GL_RENDERBUFFER_BINDING),active=glGetInteger(GL_ACTIVE_TEXTURE),fn=glGetInteger(GL_DEPTH_FUNC);
        int[] vp=new int[4];glGetIntegerv(GL_VIEWPORT,vp);glActiveTexture(GL_TEXTURE0);int tex=glGetInteger(GL_TEXTURE_BINDING_2D);
        int[] caps={GL_DEPTH_TEST,GL_CULL_FACE,GL_BLEND,GL_SCISSOR_TEST,GL_STENCIL_TEST,GL_FRAMEBUFFER_SRGB};
        boolean[] prior=new boolean[caps.length];for(int i=0;i<caps.length;i++)prior[i]=glIsEnabled(caps[i]);
        boolean write=glGetBoolean(GL_DEPTH_WRITEMASK);int row=glGetInteger(GL_UNPACK_ROW_LENGTH),sx=glGetInteger(GL_UNPACK_SKIP_PIXELS),sy=glGetInteger(GL_UNPACK_SKIP_ROWS);
        try{
            glPixelStorei(GL_UNPACK_ROW_LENGTH,0);glPixelStorei(GL_UNPACK_SKIP_PIXELS,0);glPixelStorei(GL_UNPACK_SKIP_ROWS,0);
            if(program==0)init();
            prepareShot(shot,Long.MAX_VALUE);
            prepareShot((shot+1)%6,System.nanoTime()+1_000_000L);
            glBindFramebuffer(GL_FRAMEBUFFER,fb);glViewport(0,0,W,H);for(int cap:caps)glDisable(cap);
            glDepthMask(true);glDepthFunc(GL_LESS);glClearBufferfv(GL_DEPTH,0,new float[]{1,0,0,0});glUseProgram(program);
            var s=cameras[shot];float t=progress*progress*(3-2*progress);
            var eye=s.start().lerp(s.end(),t,new Vector3f());var f=s.aim().sub(eye,new Vector3f()).normalize();var right=f.cross(new Vector3f(0,1,0),new Vector3f()).normalize();
            uniform("eye",eye);uniform("F",f);uniform("R",right);uniform("U",right.cross(f,new Vector3f()));glUniform1f(glGetUniformLocation(program,"time"),tick/20);
            glUniform1f(glGetUniformLocation(program,"flash"),flash);int tint=forest?HymnDriveRenderer.colors[shot]:COLORS[shot];if(forest)glUniform1i(glGetUniformLocation(program,"shot"),shot);glUniform3f(glGetUniformLocation(program,"rim"),((tint>>16)&255)/255f,((tint>>8)&255)/255f,(tint&255)/255f);
            glBindVertexArray(vaos[shot]);glBindTexture(GL_TEXTURE_2D,Minecraft.getInstance().getTextureManager().getTexture(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS).getId());int sky=glGetUniformLocation(program,"sky");
            glUniform1i(sky,1);glDrawArrays(GL_TRIANGLES,0,3);glUniform1i(sky,0);glEnable(GL_DEPTH_TEST);glDrawElements(GL_TRIANGLES,counts[shot]*6,GL_UNSIGNED_INT,0L);
        }finally{
            glBindFramebuffer(GL_READ_FRAMEBUFFER,read);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);glViewport(vp[0],vp[1],vp[2],vp[3]);glBindRenderbuffer(GL_RENDERBUFFER,rb);
            glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,ab);glUseProgram(pr);glBindTexture(GL_TEXTURE_2D,tex);glActiveTexture(active);glDepthFunc(fn);glDepthMask(write);
            glPixelStorei(GL_UNPACK_ROW_LENGTH,row);glPixelStorei(GL_UNPACK_SKIP_PIXELS,sx);glPixelStorei(GL_UNPACK_SKIP_ROWS,sy);
            for(int i=0;i<caps.length;i++){if(prior[i])glEnable(caps[i]);else glDisable(caps[i]);}
        }
    }
    @Override public void close(){for(int i=0;i<6;i++){glDeleteBuffers(vertices[i]);glDeleteVertexArrays(vaos[i]);}glDeleteBuffers(indices);glDeleteProgram(program);glDeleteFramebuffers(fb);glDeleteRenderbuffers(depth);releaseId();}
}
