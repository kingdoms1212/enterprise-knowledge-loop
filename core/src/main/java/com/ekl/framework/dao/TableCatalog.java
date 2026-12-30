// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S090] 2026-12-30 Base 구조: 서버 시작 때 information_schema에서 표마다 칸 목록을 읽어 DAO의 기본 SQL을 만듦
package com.ekl.framework.dao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.aop.framework.Advised;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;

/**
 * After every singleton exists (the schema migration included), reads the column lists of all tables the DAOs
 * declare with one query and prepares each DAO. A missing table or a record component without a column fails the
 * start, so a schema change and its record cannot drift apart unnoticed.
 */
@Component
class TableCatalog implements SmartInitializingSingleton {
    private static final Logger LOG = LogManager.getLogger(TableCatalog.class);
    private final ApplicationContext context;
    private final JdbcClient jdbc;

    TableCatalog(ApplicationContext context, JdbcClient jdbc) {
        this.context = context;
        this.jdbc = jdbc;
    }

    @Override
    public void afterSingletonsInstantiated() {
        var daos = new ArrayList<TableAccess<?>>();
        for (var bean : context.getBeansWithAnnotation(Repository.class).values()) {
            if (target(bean) instanceof TableAccess<?> dao) daos.add(dao);
        }
        if (daos.isEmpty()) return;
        var names = new HashSet<String>();
        daos.forEach(dao -> names.add(dao.table().qualifiedName()));
        Map<String, Set<String>> columns = new HashMap<>();
        jdbc.sql("""
                select table_schema || '.' || table_name as qualified, column_name
                  from information_schema.columns
                 where table_schema || '.' || table_name in (:names)
                """).param("names", List.copyOf(names))
                .query((row, index) -> Map.entry(row.getString(1), row.getString(2))).list()
                .forEach(entry -> columns.computeIfAbsent(entry.getKey(), key -> new HashSet<>()).add(entry.getValue()));
        for (var dao : daos) {
            dao.prepare(columns.getOrDefault(dao.table().qualifiedName(), Set.of()));
        }
        LOG.info("Prepared base SQL for {} DAOs on {} tables", daos.size(), names.size());
    }

    private static Object target(Object bean) {
        var current = bean;
        try {
            while (AopUtils.isAopProxy(current) && current instanceof Advised advised) {
                var next = advised.getTargetSource().getTarget();
                if (next == null || next == current) break;
                current = next;
            }
        } catch (Exception failure) {
            throw new IllegalStateException("cannot unwrap " + bean.getClass(), failure);
        }
        return current;
    }
}
