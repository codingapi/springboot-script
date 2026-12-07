package com.codingapi.example.content.api;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 打开根路径就进控制台，默认落在新接口 {@code /api/script/*}。
 */
@Controller
public class HomeController {

    @GetMapping("/")
    public String home() {
        return "redirect:/console/index.html?mode=modern";
    }
}
