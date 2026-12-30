// 개발 내역 (작업 번호는 회고 자료 commentList.txt와 같음)
// [S091] 2026-12-30 표 소유: 문서 판 등록·VOC 접수에 있던 파일 기록을 모음(Base insert)
package com.ekl.common.document.dao;

import java.util.UUID;

import com.ekl.common.document.Blob;
import com.ekl.framework.dao.BaseDao;
import com.ekl.framework.dao.Table;
import com.ekl.framework.dao.Values;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BlobDaoImpl extends BaseDao<Blob> implements BlobDao {
    BlobDaoImpl(JdbcClient jdbc) {
        super(jdbc, Table.of("intake.blobs", Blob.class).open().organization(null).id(null).version(null));
    }

    @Override
    public void add(String blobKey, byte[] sha256, long size, String mime, String zone, UUID actor) {
        insert(Values.of("blob_key", blobKey).and("sha256", sha256).and("size_bytes", size).and("mime", mime)
                .and("zone", zone).and("state", "ACTIVE").and("created_by", actor));
    }
}
