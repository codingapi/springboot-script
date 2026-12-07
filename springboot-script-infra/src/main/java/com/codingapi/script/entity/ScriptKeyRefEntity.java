package com.codingapi.script.entity;

import com.codingapi.script.domain.ScriptStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 脚本表。
 * <p>
 * 该实体只负责声明表结构（ddl-auto 建表 / 字段长度），读写走
 * {@code com.codingapi.script.repository.ScriptKeyRefRepositoryImpl}（JDBC）。
 * 原因是脚本的写入发生在实体监听器里，也就是 ORM flush 期间，
 * 此时通过 EntityManager 追加的写动作会被 ActionQueue 丢弃，只能走 JDBC。
 */
@Getter
@Setter
@Entity
@Table(name = "t_script_key")
@NoArgsConstructor
@AllArgsConstructor
public class ScriptKeyRefEntity {

    /**
     * 脚本key
     */
    @Id
    @Column(name = "id", length = 64)
    private String key;

    /**
     * 元信息类型
     * <p>
     * 允许为空：脚本字段没有声明 {@code @GroovyScript(type)} 时框架只存正文，
     * 不猜测类型；已存在行的类型在覆盖写入时保持不变（coalesce）。
     */
    @Column(name = "meta_type", length = 64)
    private String metaType;

    /**
     * 脚本内容
     * <p>
     * 脚本正文不能按默认 varchar(255) 建表，一段普通的 Groovy 脚本就会超长。
     */
    @Lob
    @Column(name = "content", nullable = false)
    private String content;

    /**
     * 更新时间
     */
    @Column(name = "update_time")
    private long updateTime;

    /**
     * 状态：{@link ScriptStatus#READY} / {@link ScriptStatus#DRAFT}
     * <p>
     * 可空是刻意的：升级前的历史行没有这一列，ddl-auto 只会加一个可空列，
     * 存量行读出来是 null，语义等同正式脚本（见 {@link ScriptStatus#of(String)}）。
     * 这样就避免了「加非空列导致升级失败」和「必须洗数据」两件事。
     * <p>
     * 必须声明 {@code EnumType.STRING}：Hibernate 对枚举的默认映射是序号（ORDINAL），
     * 那样枚举一旦增删值，库里的历史行语义就全错了。
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 16)
    private ScriptStatus status;
}
