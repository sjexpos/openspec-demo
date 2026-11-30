import { choice, noul, score } from "./utils.mts";

export const TICKET_QUESTIONS = {
    category: choice("What kind of ticket is it?", {
        bug: "It is something which used to be worked fine, and it is failling righ now.",
        feature: "It is making a request of something new or asking for a change",
        tech_debt: "Refactoring, cleanup, dependencies, automated testing, compliance, or internal improvements with no visible change to the customer",
        documentation: "It is requesting for code documentation, API documentation, improve documentation, create mermaid diagram",
    }),

    priority: choice("What priority does this ticket deserve based on its impact on the business today? Don't be misled by the alarming wording.", {
        critical: "It blocks operations in production and there is no alternative path. Example: a certain entity cannot be created.",
        alta: "Important, but there is an alternative way to perform the action. Examples: broken login in a browser, expiring sessions, security vulnerabilities, legal or tax obligations, new payment methods, checkout testing.",
        media: "Annoying but with a solution or limited scope. Examples: slow reports, broken design on one device, search or export errors, emails or notifications that don't arrive or arrive late, internal refactors, new dashboards, useful but not urgent new pages or buttons.",
        baja: "Cosmetic, desirable, or a question about how to use the product. Examples: dark mode, slightly blurry images, \"how do I export…?\", \"can I change…?\".",
    }),

    needs_human: noul("Is the ticket too ambiguous or contradictory to classify without a person?", {
        true: "Key information is missing, the form is empty, or it asks for two different things.",
        false: "It has enough detail to decide",
    }),
};