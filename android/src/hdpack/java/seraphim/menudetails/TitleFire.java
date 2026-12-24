package seraphim.menudetails;

import java.lang.reflect.Field;
import legend.core.renderer.*;
import legend.game.title.*;
import legend.game.tmd.TmdObjTable1c;

// Reuses the project's ArenaRuntime Draw pattern. The wrapper exists only on
// 5719's single queued mesh. The title state owns and disposes its own geometry.
final class TitleFire {
    private final FireShader shader=new FireShader();
    private final Field source,object;
    private Draw draw;

    TitleFire()throws ReflectiveOperationException{
        source=Ttle.class.getDeclaredField("_800c66d0");
        object=TmdObjTable1c.class.getDeclaredField("obj");
        source.setAccessible(true); object.setAccessible(true);
    }
    void update(Object state,RenderBatch batch,Field mesh)throws IllegalAccessException{
        var tmd=state instanceof Ttle?(TmdRenderingStruct)source.get(state):null;
        var original=tmd!=null && tmd.count_08==1?(Obj)object.get(tmd.dobj2s_00[0].tmd_08):null;
        if(draw!=null && draw.original!=original){
            draw.delete();draw=null;shader.release();
        }
        if(original==null || !shader.available())return;
        for(int i=0;i<batch.modelPool.size();i++){
            var q=batch.modelPool.get(i);
            if(q instanceof QueuedModelTmd && mesh.get(q)==original){
                if(draw==null)draw=new Draw(original);
                mesh.set(q,draw);
            }
        }
    }
    private final class Draw extends Obj {
        final Obj original;
        Draw(Obj obj){
            super("Title fire "+obj.name);
            original=obj;persistent=true;
        }
        public boolean useBackfaceCulling(){return original.useBackfaceCulling();}
        public boolean hasTexture(){return original.hasTexture();}
        public boolean hasTexture(int layer){return original.hasTexture(layer);}
        public boolean hasTranslucency(){return original.hasTranslucency();}
        public boolean hasTranslucency(int layer){return original.hasTranslucency(layer);}
        public boolean shouldRender(Translucency t){return original.shouldRender(t);}
        public boolean shouldRender(Translucency t,int i){return original.shouldRender(t,i);}
        public int getLayers(){return original.getLayers();}
        public void render(int layer,int start,int count){
            int previous=shader.bind();
            try{original.render(layer,start,count);}finally{shader.restore(previous);}
        }
        public void render(Translucency t,int layer,int start,int count){
            int previous=shader.bind();
            try{original.render(t,layer,start,count);}finally{shader.restore(previous);}
        }
        protected void performDelete(){}
    }
}