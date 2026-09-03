package com.example.miaoshadao.tool;

public class ApiResponse <T>{
    private int code;
    private String message;
    private T data;

    public ApiResponse(){}
    public ApiResponse(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> ApiResponse<T> ok(T data){
        return new ApiResponse<T>(200, "操作成功", data);
    }

    public static <T> ApiResponse<T> error(int code ,T data){
        return new ApiResponse<T>(code, "error", data);
    }
    public static <T> ApiResponse<T> fail(int code, String message){
        return new ApiResponse<T>(code, message, null);
    }
    public int getCode() { return code; }
    public String getMessage() { return message; }
    public T getData() { return data; }
    public void setCode(int code) { this.code = code; }
    public void setMessage(String message) { this.message = message; }
    public void setData(T data) { this.data = data; }
}
