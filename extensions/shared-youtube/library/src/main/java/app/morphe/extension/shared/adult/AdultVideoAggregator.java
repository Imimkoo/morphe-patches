package app.morphe.extension.shared.adult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
/** Bounded parallel aggregator with per-source timeouts and partial failure isolation. */
public final class AdultVideoAggregator {
    private final AdultSourceRegistry registry;private final ExecutorService executor;private final long timeoutMs;
    public AdultVideoAggregator(AdultSourceRegistry r,ExecutorService e){this(r,e,8000L);}
    public AdultVideoAggregator(AdultSourceRegistry r,ExecutorService e,long timeout){
        if(r==null||e==null)throw new IllegalArgumentException("Registry and executor required");
        registry=r;executor=e;timeoutMs=Math.max(250L,timeout);
    }
    public UnifiedAdultVideoPage home(Map<String,String> cursors,int size){return collect(null,cursors,size);}
    public UnifiedAdultVideoPage search(String q,Map<String,String> cursors,int size){
        return q==null||q.trim().isEmpty()?home(cursors,size):collect(q.trim(),cursors,size);
    }
    private UnifiedAdultVideoPage collect(String query,Map<String,String> cursors,int size){
        int limit=Math.max(1,Math.min(50,size));Map<String,String> tokens=cursors==null?Collections.emptyMap():cursors;
        List<AdultVideoSource> sources=registry.getEnabledSources();
        Map<String,Future<AdultVideoPage>> work=new LinkedHashMap<>();
        for(AdultVideoSource s:sources){
            String token=tokens.getOrDefault(s.getSourceId(),"");
            work.put(s.getSourceId(),executor.submit(()->query==null?s.getHomePage(token,limit):s.search(query,token,limit)));
        }
        List<AdultVideo> all=new ArrayList<>();Map<String,String> next=new LinkedHashMap<>(),errors=new LinkedHashMap<>();
        for(AdultVideoSource s:sources){
            String id=s.getSourceId();
            try{
                AdultVideoPage p=work.get(id).get(timeoutMs,TimeUnit.MILLISECONDS);
                if(p==null){errors.put(id,"Empty provider response");registry.recordFailure(id,errors.get(id));continue;}
                for(AdultVideo v:p.getVideos())if(v!=null&&id.equals(v.getSourceId()))all.add(v);
                if(p.hasMore())next.put(id,p.getNextPageToken());
                registry.recordSuccess(id,System.currentTimeMillis(),"Discovery request succeeded");
            }catch(TimeoutException ex){work.get(id).cancel(true);errors.put(id,"Timed out");registry.recordFailure(id,"Timed out");}
            catch(ExecutionException ex){Throwable c=ex.getCause()==null?ex:ex.getCause();errors.put(id,c.getClass().getSimpleName());registry.recordFailure(id,errors.get(id));}
            catch(InterruptedException ex){Thread.currentThread().interrupt();errors.put(id,"Interrupted");break;}
            catch(Exception ex){errors.put(id,ex.getClass().getSimpleName());registry.recordFailure(id,errors.get(id));}
        }
        Map<String,AdultVideo> unique=new LinkedHashMap<>();
        java.util.HashSet<String> canonicalUrls=new java.util.HashSet<>();
        for(AdultVideo v:all){
            if(unique.containsKey(v.getStableId())||canonicalUrls.contains(v.getCanonicalUrl()))continue;
            unique.put(v.getStableId(),v);canonicalUrls.add(v.getCanonicalUrl());
        }
        List<AdultVideo> result=new ArrayList<>(unique.values());
        result.sort(Comparator.comparingLong(AdultVideo::getPublishedAtMs).reversed());
        return new UnifiedAdultVideoPage(result,next,errors);
    }
}
