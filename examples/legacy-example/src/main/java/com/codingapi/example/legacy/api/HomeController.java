package com.codingapi.example.legacy.api;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 打开根路径就进控制台，省得记地址。
 * <p>
 * {@code mode=legacy} 让界面默认落在旧接口 {@code /api/groovy-script/*} 上；
 * 界面上可以切到新接口，两个接口操作的是同一批脚本数据。
 */
@Controller
public class HomeController {

    @GetMapping("/")
    public String home() {
        return "redirect:/console/index.html?mode=legacy";
    }
}
