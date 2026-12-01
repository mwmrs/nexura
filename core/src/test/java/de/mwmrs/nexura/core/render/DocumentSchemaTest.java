package de.mwmrs.nexura.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.access.Role;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DocumentSchemaTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    static JsonNode allBlocks() throws IOException {
        try (InputStream in = DocumentSchemaTest.class.getResourceAsStream("/render/all-blocks.json")) {
            return JSON.readTree(in);
        }
    }

    private static JsonNode doc(String blocks) throws IOException {
        return JSON.readTree("{\"type\":\"doc\",\"content\":[" + blocks.replace('\'', '"') + "]}");
    }

    @Test
    void acceptsEveryV1BlockFromAdmins() throws IOException {
        assertEquals(List.of(), DocumentSchema.check(allBlocks(), Role.ADMIN));
    }

    @Test
    void htmlBlockIsReservedForAdmins() throws IOException {
        List<String> errors = DocumentSchema.check(doc("{'type':'html','attrs':{'html':'<p>x</p>'}}"), Role.EDITOR);
        assertEquals(List.of("/content/0: the html block is reserved for admins"), errors);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "{'type':'script'}                                                         | 'script' is not allowed in doc",
            "{'type':'heading','attrs':{'level':1},'content':[]}                       | attrs/level: must be",
            "{'type':'heading','content':[]}                                           | attrs/level: required",
            "{'type':'paragraph','attrs':{'style':'color:red'}}                        | attrs/style: unknown attribute",
            "{'type':'paragraph','content':[{'type':'paragraph'}]}                     | is not allowed in paragraph",
            "{'type':'paragraph','content':[{'type':'text','text':'x','marks':[{'type':'link','attrs':{'href':'javascript:alert(1)'}}]}]} | attrs/href: must be",
            "{'type':'paragraph','content':[{'type':'text','text':'x','marks':[{'type':'font'}]}]} | unknown mark",
            "{'type':'paragraph','content':[{'type':'text','text':''}]}                | /text: must be non-empty",
            "{'type':'paragraph','onclick':'x'}                                        | onclick: unknown property",
            "{'type':'embed','attrs':{'url':'https://evil.example/v'}}                 | attrs/url: must be",
            "{'type':'embed','attrs':{'url':'https://youtu.be/dQw4w9WgXcQ','height':20}} | attrs/height: must be",
            "{'type':'embed','attrs':{'url':'https://youtu.be/dQw4w9WgXcQ','height':'400'}} | attrs/height: must be",
            "{'type':'button','attrs':{'text':'x','url':'javascript:x'}}               | attrs/url: must be",
            "{'type':'image','attrs':{'mediaId':'../../etc/passwd'}}                   | attrs/mediaId: must be",
            "{'type':'audio'}                                                          | attrs/mediaId: required",
            "{'type':'audio','attrs':{'mediaId':'0f8fad5b-d9cb-469f-a165-70867728950e','align':'wide'}} | attrs/align: unknown",
            "{'type':'video','attrs':{'mediaId':'https://evil.example/v.mp4'}}         | attrs/mediaId: must be",
            "{'type':'video','attrs':{'mediaId':'0f8fad5b-d9cb-469f-a165-70867728950e','src':'x'}} | attrs/src: unknown",
            "{'type':'callout','attrs':{'variant':'danger'},'content':[{'type':'paragraph'}]} | attrs/variant: must be",
            "{'type':'columns','content':[{'type':'column','content':[{'type':'paragraph'}]}]} | 2 or 3 columns",
            "{'type':'bulletList','content':[{'type':'paragraph'}]}                    | is not allowed in bulletList",
            "{'type':'bulletList','content':[]}                                        | needs content",
            "{'type':'codeBlock','content':[{'type':'text','text':'x','marks':[{'type':'bold'}]}]} | text has no marks",
            "{'type':'horizontalRule','content':[{'type':'paragraph'}]}                | has no content",
            "{'type':'table','attrs':{'align':'huge'},'content':[{'type':'tableRow','content':[{'type':'tableCell','content':[{'type':'paragraph'}]}]}]} | attrs/align: must be"})
    void rejectsInvalidNodes(String block, String expectedError) throws IOException {
        List<String> errors = DocumentSchema.check(doc(block), Role.ADMIN);
        assertTrue(errors.stream().anyMatch(e -> e.contains(expectedError)), () -> errors.toString());
    }

    @Test
    void rejectsNonDocumentsAndExcessiveNesting() throws IOException {
        assertEquals(List.of("/: must be an object of type doc"), DocumentSchema.check(JSON.readTree("[]"), Role.ADMIN));
        String nested = "{'type':'paragraph'}";
        for (int i = 0; i < DocumentSchema.MAX_DEPTH + 2; i++) {
            nested = "{'type':'blockquote','content':[" + nested + "]}";
        }
        assertTrue(DocumentSchema.check(doc(nested), Role.ADMIN).stream().anyMatch(e -> e.contains("nested deeper")));
    }

    @Test
    void validateThrowsWithAllErrors() throws IOException {
        InvalidDocumentException e = assertThrows(InvalidDocumentException.class,
                () -> DocumentSchema.validate(doc("{'type':'x'},{'type':'y'}"), Role.ADMIN));
        assertEquals(2, e.errors().size());
    }
}
