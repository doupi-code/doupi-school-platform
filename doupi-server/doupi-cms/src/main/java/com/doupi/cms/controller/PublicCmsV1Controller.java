package com.doupi.cms.controller;
import com.doupi.cms.service.PublicCmsService;
import com.doupi.common.core.domain.ApiV1Response;
import com.doupi.common.exception.ServiceException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DataAccessException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
@RestController
@RequestMapping("/api/v1/public")
public class PublicCmsV1Controller {
    private final PublicCmsService service;
    public PublicCmsV1Controller(PublicCmsService service) { this.service=service; }
    @GetMapping("/site") public ResponseEntity<ApiV1Response> site() { return ok(service.site()); }
    @GetMapping("/articles") public ResponseEntity<ApiV1Response> articles(@RequestParam(defaultValue="updates") String kind,@RequestParam(defaultValue="0") long afterId,@RequestParam(defaultValue="20") int limit) { return ok(service.articles(kind,afterId,limit)); }
    @GetMapping("/articles/{id}") public ResponseEntity<ApiV1Response> article(@PathVariable long id) { return ok(service.article(id)); }
    @GetMapping("/pages/{slug}") public ResponseEntity<ApiV1Response> page(@PathVariable String slug) { return ok(service.page(slug)); }
    @GetMapping("/pages") public ResponseEntity<ApiV1Response> pageBySlug(@RequestParam String slug) { return ok(service.page(slug)); }
    @ExceptionHandler(ServiceException.class) public ResponseEntity<ApiV1Response> problem(ServiceException e) { int status=e.getCode()==null?422:e.getCode(); return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ApiV1Response.of(status,e.getMessage(),null)); }
    @ExceptionHandler(DataAccessException.class) public ResponseEntity<ApiV1Response> unavailable() { return problem(new ServiceException("公开内容暂不可用",503)); }
    @ExceptionHandler(MethodArgumentTypeMismatchException.class) public ResponseEntity<ApiV1Response> invalid() { return problem(new ServiceException("查询参数无效",400)); }
    private ResponseEntity<ApiV1Response> ok(Object data) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiV1Response.of(0,"ok",data)); }
}
