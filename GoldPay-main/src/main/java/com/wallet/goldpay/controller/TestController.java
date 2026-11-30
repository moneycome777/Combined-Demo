package com.wallet.goldpay.controller;

import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;


@RestController
public class TestController {


    @GetMapping("test")
    public String Test() {
        return "test without param ";
    }

    @GetMapping("test-param")
    public String Test(@RequestParam String param) {
        return "test, param : " + param;
    }
    
}