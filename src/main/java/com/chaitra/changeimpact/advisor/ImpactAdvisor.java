package com.chaitra.changeimpact.advisor;

/** Turns the engine's numbers into advice a traveller can act on. */
public interface ImpactAdvisor {

    Advice advise(AdviceContext context);
}
