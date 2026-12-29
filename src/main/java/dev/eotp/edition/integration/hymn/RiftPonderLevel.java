package dev.eotp.edition.integration.hymn;

import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

/** A read-only Ponder level backed by the captured block states, independent of destination chunks. */
final class RiftPonderLevel extends PonderLevel {
    record Sample(Vector3f start, Vector3f end, Vector3f aim, int[] clip, int side, int height,
                  BlockPos origin, BlockState[] palette, char[] cells, char[] optics) {}
    private final Sample sample;
    private static final Direction[] FACES = Direction.values();

    static Sample read(ResourceManager resources, ResourceLocation id) throws IOException {
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(resources.open(id))))) {
            if (in.readInt() != 0x50524631) throw new IOException("Invalid rift sample " + id);
            var start = vector(in); var end = vector(in); var aim = vector(in);
            int[] clip = new int[6];
            for (int j=0; j<6; j++) clip[j]=in.readInt();
            int side = in.readInt(), height = in.readInt();
            if (side < 1 || side > 128 || height < 1 || height > 256) throw new IOException("Invalid rift dimensions");
            var origin = new BlockPos(in.readInt(), in.readInt(), in.readInt());
            int size = in.readInt();
            if (size < 1 || size > 65535) throw new IOException("Invalid rift palette");
            var palette = new BlockState[size+1];
            palette[0] = Blocks.AIR.defaultBlockState();
            for (int i=1; i<palette.length; i++) {
                var key = ResourceLocation.parse(in.readUTF());
                var state = BuiltInRegistries.BLOCK.getOptional(key).orElse(Blocks.AIR).defaultBlockState();
                int properties = in.readInt();
                if (properties < 0 || properties > 64) throw new IOException("Invalid property count");
                for (int j=0; j<properties; j++) {
                    var property = state.getBlock().getStateDefinition().getProperty(in.readUTF());
                    String value = in.readUTF();
                    if (property != null) state = withValue(state, property, value);
                }
                if (key.getPath().endsWith("_boss_spawner") || state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT)
                        || state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_BLOCK)) state=palette[0];
                palette[i] = state;
            }
            var cells = new char[side*side*height];
            for (int i=0; i<cells.length; i++) {
                cells[i] = in.readChar();
                if (cells[i]>=palette.length) throw new IOException("Invalid palette index");
            }
            int n=in.readInt();
            if (n<0 || n>cells.length) throw new IOException("Invalid palace optics count");
            char[] optics=n==0?null:new char[cells.length];
            for(int i=0;i<n;i++) {
                int pos=in.readInt(), variant=in.readUnsignedByte(), hue=in.readUnsignedByte();
                if(pos<0 || pos>=cells.length || variant>=16 || hue>239) throw new IOException("Invalid palace optics");
                optics[pos]=(char)((variant+1)<<8 | hue);
            }
            if(in.read()!=-1) throw new IOException("Trailing rift sample data");
            return new Sample(start,end,aim,clip,side,height,origin,palette,cells,optics);
        }
    }

    private static Vector3f vector(DataInputStream in) throws IOException {
        return new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
    }
    private static <T extends Comparable<T>> BlockState withValue(BlockState state, Property<T> property, String text) {
        return property.getValue(text).map(v -> state.setValue(property,v)).orElse(state);
    }
    RiftPonderLevel(Sample sample, Level client) {
        super(BlockPos.ZERO, client);
        this.sample=sample;
    }
    @Override public BlockState getBlockState(BlockPos pos) {
        if(sample==null) return Blocks.AIR.defaultBlockState();
        int x=pos.getX(), y=pos.getY(), z=pos.getZ(), side=sample.side;
        if(x<0||y<0||z<0||x>=side||y>=sample.height||z>=side) return Blocks.AIR.defaultBlockState();
        return sample.palette[sample.cells[(y*side+z)*side+x]];
    }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }

    /** Build visible faces with the active resource pack's baked models and stitched block atlas. */
    static final class Baker {
        private final RiftPonderLevel world;
        private final Sample s;
        private final BakedModel[] models;
        private final TextureAtlasSprite[] override;
        private final int[] tones;
        private final TextureAtlasSprite[] palace = new TextureAtlasSprite[16];
        private final RandomSource random = RandomSource.create();
        private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos(), neighbor=new BlockPos.MutableBlockPos();
        private ByteBuffer mesh=ByteBuffer.allocate(64*1024).order(ByteOrder.nativeOrder());
        private int x,y,z;
        Baker(Sample sample, Level level) {
            s=sample;
            world=new RiftPonderLevel(s,level);
            var mc=Minecraft.getInstance();
            var renderer=mc.getBlockRenderer();
            var atlas=mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            models=new BakedModel[s.palette.length]; override=new TextureAtlasSprite[models.length]; tones=new int[models.length];
            for(int i=1;i<models.length;i++) {
                var state=s.palette[i];
                if(state.isAir()) continue;
                String name=BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
                boolean water=state.is(Blocks.WATER), lava=state.is(Blocks.LAVA);
                if(!water && !lava && state.getRenderShape()!=RenderShape.MODEL) continue;
                models[i]=renderer.getBlockModel(water||lava?Blocks.STONE.defaultBlockState():state);
                if(water||lava) override[i]=atlas.apply(ResourceLocation.withDefaultNamespace("block/"+(water?"water_still":"lava_still")));
                tones[i]=water?2:lava||name.contains("fire_jet")?4:
                        (name.contains("leaves")&&!name.contains("magic")||state.is(Blocks.GRASS_BLOCK)||state.is(Blocks.FERN)
                        ||state.is(Blocks.VINE)||state.is(Blocks.SHORT_GRASS)||state.is(Blocks.TALL_GRASS))?1:0;
            }
            if(s.optics!=null)
                for(int i=0;i<16;i++) palace[i]=atlas.apply(ResourceLocation.fromNamespaceAndPath("twilightforest","block/aurora_block_"+i));
            x=s.clip[0]; y=s.clip[1]; z=s.clip[2];
        }
        boolean advance(long deadline) {
            int[] c=s.clip;
            int iterations=0;
            while(y<=Math.min(c[4],s.height-1)) {
                emit();
                if(++x>Math.min(c[3],s.side-1)) {
                    x=c[0];
                    if(++z>Math.min(c[5],s.side-1)) {z=c[2];y++;}
                }
                if((++iterations&255)==0 && System.nanoTime()>=deadline) return false;
            }
            return true;
        }
        private void emit() {
            int offset=(y*s.side+z)*s.side+x, index=s.cells[offset];
            var model=models[index];
            if(model==null) return;
            pos.set(x,y,z);
            var state=s.palette[index];
            int visible=0;
            for(var face:FACES) {
                neighbor.setWithOffset(pos,face);
                if(neighbor.getX()<0 || neighbor.getZ()<0 || neighbor.getY()<0 || neighbor.getX()>=s.side
                        || neighbor.getZ()>=s.side || neighbor.getY()>=s.height) continue;
                var adjacent=world.getBlockState(neighbor);
                if(adjacent==state && (override[index]!=null || tones[index]==1)) continue;
                if(Block.shouldRenderFace(state,world,pos,face,neighbor)) visible |= 1<<face.ordinal();
            }
            if(visible==0) return;
            int optical=s.optics==null?0:s.optics[offset], tone=optical==0?tones[index]:16+(optical&255);
            var replacement=optical==0?override[index]:palace[(optical>>>8)-1];
            long seed=state.getSeed(pos.offset(s.origin));
            var data=model.getModelData(world,pos,state,ModelData.EMPTY);
            for(int i=0;i<=FACES.length;i++) {
                var face=i==FACES.length?null:FACES[i];
                if(face!=null && (visible&(1<<i))==0) continue;
                random.setSeed(seed);
                for(var q:model.getQuads(state,face,random,data,null)) {
                    int t=state.is(Blocks.GRASS_BLOCK)&&q.getDirection()!=Direction.UP&&!q.isTinted()?0:tone;
                    quad(q,replacement,t);
                }
            }
        }
        private void quad(BakedQuad q, TextureAtlasSprite replacement, int tone) {
            if(mesh.remaining()<64) {
                var larger=ByteBuffer.allocate(mesh.capacity()*2).order(ByteOrder.nativeOrder());
                larger.put(mesh.flip());mesh=larger;
            }
            var d=q.getDirection();
            int shade=175+d.getStepY()*35+d.getStepX()*11+d.getStepZ()*14;
            int[] v=q.getVertices(); int stride=v.length/4;
            for(int p=0;p<v.length;p+=stride) {
                mesh.putShort((short)Math.round((x+Float.intBitsToFloat(v[p]))*128));
                mesh.putShort((short)Math.round((y+Float.intBitsToFloat(v[p+1]))*128));
                mesh.putShort((short)Math.round((z+Float.intBitsToFloat(v[p+2]))*128));
                mesh.put((byte)shade).put((byte)tone);
                float u=Float.intBitsToFloat(v[p+4]), vv=Float.intBitsToFloat(v[p+5]);
                if(replacement!=null) {
                    u=replacement.getU(q.getSprite().getUOffset(u)); vv=replacement.getV(q.getSprite().getVOffset(vv));
                }
                mesh.putFloat(u).putFloat(vv);
            }
        }
        ByteBuffer finish() {
            mesh.flip();
            return BufferUtils.createByteBuffer(mesh.remaining()).put(mesh).flip();
        }
    }
}
