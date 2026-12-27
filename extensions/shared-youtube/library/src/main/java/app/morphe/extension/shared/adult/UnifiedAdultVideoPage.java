package app.morphe.extension.shared.adult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
/** Merged catalog page, retaining one continuation cursor per provider. */
public final class UnifiedAdultVideoPage {
    private final List<AdultVideo> videos;private final Map<String,String> tokens,errors;
    public UnifiedAdultVideoPage(List<AdultVideo> v,Map<String,String> t,Map<String,String> e){
        videos=v==null?Collections.emptyList():Collections.unmodifiableList(new ArrayList<>(v));
        tokens=t==null?Collections.emptyMap():Collections.unmodifiableMap(new LinkedHashMap<>(t));
        errors=e==null?Collections.emptyMap():Collections.unmodifiableMap(new LinkedHashMap<>(e));
    }
    public List<AdultVideo> getVideos(){return videos;}
    public Map<String,String> getNextPageTokens(){return tokens;}
    public Map<String,String> getSourceErrors(){return errors;}
}
