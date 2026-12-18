package cn.edu.lostfound.common;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Stable JSON field names across MySQL and H2 column-label casing. */
public final class SqlRows {
    private SqlRows() {}
    public static List<Map<String,Object>> query(JdbcTemplate jdbc,String sql,Object... arguments) {
        return jdbc.query(sql,(rs,row)->{
            Map<String,Object> values=new LinkedHashMap<>();
            var metadata=rs.getMetaData();
            for(int i=1;i<=metadata.getColumnCount();i++) {
                String[] words=metadata.getColumnLabel(i).toLowerCase(Locale.ROOT).split("_");
                StringBuilder key=new StringBuilder(words[0]);
                for(int w=1;w<words.length;w++) if(!words[w].isEmpty())
                    key.append(Character.toUpperCase(words[w].charAt(0))).append(words[w].substring(1));
                Object value=rs.getObject(i);
                if(value instanceof java.sql.Timestamp timestamp) value=timestamp.toLocalDateTime().toString();
                values.put(key.toString(),value);
            }
            return values;
        },arguments);
    }
}

