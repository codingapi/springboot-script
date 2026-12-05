package com.codingapi.script.entity;

import com.codingapi.script.convert.ScriptKeyRefConverter;
import com.codingapi.script.domain.ScriptKeyRef;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
@Entity
@Table(name = "t_order")
public class OrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    private String name;

    @Convert(converter = ScriptKeyRefConverter.class)
    private ScriptKeyRef script;

}
