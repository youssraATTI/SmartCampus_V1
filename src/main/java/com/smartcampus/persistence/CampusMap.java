package com.smartcampus.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** Shared PostgreSQL records for the lab. Reads go to PostgreSQL, never a per-pod cache. */
public final class CampusMap<T> extends AbstractMap<String,T> {
    private final JdbcTemplate db;
    private final String kind;
    private final Class<T> type;
    private final ObjectMapper json = new ObjectMapper();

    public CampusMap(JdbcTemplate db, String kind, Class<T> type) {
        this.db = db;
        this.kind = kind;
        this.type = type;
    }
    private T decode(String raw) {
        try { return json.readValue(raw, type); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
    private String encode(T value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalArgumentException(ex); }
    }
    @Override public T get(Object key) {
        return db.query("select payload from campus_records where kind=? and id=?",
            (rs,i) -> decode(rs.getString(1)), kind,key).stream().findFirst().orElse(null);
    }
    @Override public boolean containsKey(Object key) { return get(key) != null; }
    @Override public T put(String key,T value) {
        T old = get(key);
        db.update("insert into campus_records(kind,id,payload) values (?,?,?) " +
            "on conflict(kind,id) do update set payload=excluded.payload", kind,key,encode(value));
        return old;
    }
    @Override public T putIfAbsent(String key,T value) {
        int inserted = db.update("insert into campus_records(kind,id,payload) values (?,?,?) " +
            "on conflict(kind,id) do nothing",kind,key,encode(value));
        return inserted == 1 ? null : get(key);
    }
    @Override public T remove(Object key) {
        return db.query("delete from campus_records where kind=? and id=? returning payload",
            (rs,i) -> decode(rs.getString(1)),kind,key).stream().findFirst().orElse(null);
    }
    @Override public void clear() { db.update("delete from campus_records where kind=?",kind); }
    @Override public Set<Entry<String,T>> entrySet() {
        return new LinkedHashSet<>(db.query("select id,payload from campus_records where kind=? order by seq",
            (rs,i) -> Map.entry(rs.getString(1),decode(rs.getString(2))),kind));
    }
}
