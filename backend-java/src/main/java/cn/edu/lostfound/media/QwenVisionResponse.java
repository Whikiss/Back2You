package cn.edu.lostfound.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class QwenVisionResponse {
    private QwenVisionResponse() {}

    public static Map<String,Object> parse(ObjectMapper mapper,String responseBody) {
        try {
            JsonNode root=mapper.readTree(responseBody);
            String content=root.at("/choices/0/message/content").asText("").trim();
            if(content.startsWith("```")) {
                content=content.replaceFirst("^```(?:json)?\\s*","").replaceFirst("\\s*```$","");
            }
            JsonNode data=mapper.readTree(content);
            Map<String,Object> result=new LinkedHashMap<>();
            result.put("objectType",text(data,"objectType",40));
            result.put("colors",strings(data,"colors",6,20));
            result.put("materials",strings(data,"materials",6,20));
            result.put("brand",text(data,"brand",60));
            result.put("shape",text(data,"shape",60));
            result.put("features",strings(data,"features",8,80));
            result.put("caption",text(data,"caption",240));
            if(((String)result.get("objectType")).isBlank()
                    && ((String)result.get("caption")).isBlank()
                    && ((List<?>)result.get("features")).isEmpty()) {
                throw new IllegalArgumentException("Qwen response contains no usable vision features");
            }
            return result;
        } catch(IllegalArgumentException e) {
            throw e;
        } catch(Exception e) {
            throw new IllegalArgumentException("Unable to parse Qwen vision response",e);
        }
    }

    private static String text(JsonNode data,String field,int max) {
        String value=data.path(field).asText("").strip();
        return value.length()>max?value.substring(0,max):value;
    }

    private static List<String> strings(JsonNode data,String field,int limit,int maxLength) {
        List<String> result=new ArrayList<>();
        JsonNode values=data.path(field);
        if(!values.isArray()) return result;
        for(JsonNode value:values) {
            String text=value.asText("").strip();
            if(text.isBlank()) continue;
            result.add(text.length()>maxLength?text.substring(0,maxLength):text);
            if(result.size()>=limit) break;
        }
        return result;
    }
}
