package com.z365.coreapi.questions;

import jakarta.validation.Validator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.z365.coreapi.questions.QuestionModel.*;

/** Reviewed by operators through Studio; importing never publishes or impersonates a reviewer. */
@Service
class OfficialQuestionCollection {
    static final String ID="z365-comprehension-foundations-v1";
    private final QuestionStore store;
    private final QuestionService questions;
    private final Validator validator;
    OfficialQuestionCollection(QuestionStore store,QuestionService questions,Validator validator) {
        this.store=store;this.questions=questions;this.validator=validator;
    }
    record ImportResult(String collectionId,int imported,boolean alreadyImported) {}
    List<Definition> definitions() {
        return definitions("comprehension-foundations-v1");
    }
    List<Definition> definitions(String name) {
        try(var input=new ClassPathResource("questions/"+name+".json").getInputStream()) {
            return List.of(store.decode(new String(input.readAllBytes(),StandardCharsets.UTF_8),Definition[].class));
        } catch(IOException error) { throw new IllegalStateException("Built-in collection could not be loaded",error); }
    }
    ImportResult importCodingStarter(Authentication auth) {
        QuestionService.staff(auth);
        String name = "coding-starter-v1";
        String collectionId = "z365-" + name;
        String author = QuestionService.actor(auth);
        return store.tx(() -> {
            int claimed = store.database().update("""
                INSERT INTO question_collection_imports (collection_id,author_id) VALUES (?,?)
                ON CONFLICT (collection_id) DO NOTHING
                """, collectionId, author);
            if (claimed == 0) return new ImportResult(collectionId, 0, true);
            List<Definition> drafts = definitions(name);
            for (Definition draft : drafts) {
                if (!validator.validate(draft).isEmpty() || draft.type() != Type.CODING || !draft.aiAssisted())
                    throw new IllegalStateException("Invalid coding starter draft");
                questions.create(draft, Source.OFFICIAL, auth);
            }
            store.audit(author, "OFFICIAL_COLLECTION_IMPORTED", null, null, null,
                    collectionId + ": " + drafts.size() + " drafts awaiting runner validation and review.");
            return new ImportResult(collectionId, drafts.size(), false);
        });
    }
    ImportResult importDrafts(Authentication auth) {
        QuestionService.staff(auth);
        return store.tx(()->{
            // The import ledger serializes concurrent imports without partial duplicate collections.
            int claimed=store.database().update("INSERT INTO question_collection_imports (collection_id,author_id) VALUES (?,?) ON CONFLICT (collection_id) DO NOTHING",ID,QuestionService.actor(auth));
            if(claimed==0) return new ImportResult(ID,0,true);
            int count=0;
            for(Definition definition:definitions()) {
                if(!validator.validate(definition).isEmpty() || !definition.aiAssisted() || definition.type()!=Type.COMPREHENSION)
                    throw new IllegalStateException("Invalid built-in draft");
                Version v=questions.create(definition,Source.OFFICIAL,auth);
                v=questions.validate(v.id(),new ActionRequest(v.revision(),null),auth);
                if(v.status()!=Status.VALIDATED) throw new IllegalStateException("Built-in reference validation failed: "+definition.title());
                questions.transition(v.id(),"request-review",new ActionRequest(v.revision(),"Built-in AI-assisted collection; independent content, difficulty and edge-case review required."),auth);
                count++;
            }
            store.audit(QuestionService.actor(auth),"OFFICIAL_COLLECTION_IMPORTED",null,null,null,ID+": "+count+" validated drafts submitted for independent review; none published.");
            return new ImportResult(ID,count,false);
        });
    }
}
